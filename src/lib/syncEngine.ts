/**
 * Mesin sinkronisasi web untuk Google Drive (rilis 1.5.0, sesi server 1.7.4).
 *
 * - Login Google memakai Authorization Code + PKCE dengan client_id publik dari
 *   `VITE_GOOGLE_CLIENT_ID`; halaman dialihkan ke Google lalu kembali dengan
 *   `?code=...&state=...`. Penukaran kode memakai backend `/api/auth/token`
 *   yang memegang client secret di server.
 * - Refresh token disimpan backend di cookie HttpOnly terenkripsi; peramban
 *   hanya memegang access token di memori. Saat access token kedaluwarsa,
 *   mesin memanggil `/api/auth/refresh`. Bila 401, pengguna diminta masuk ulang.
 * - Token tidak pernah masuk `libratamentum.v1` maupun ekspor JSON.
 * - Berkas kanonik `libratamentum.json` di `appDataFolder` lewat Drive API v2
 *   supaya `If-Match` ditegakkan (412 → tarik, gabung, tulis ulang, maks 3 kali).
 * - Tarik tiap 8 detik (dengan jeda acak kecil) selama tab terlihat dan online.
 * - Perubahan lokal diantrekan dan diunggah setelah jeda 2 detik.
 */

import { exportJson, mergeDataWithConflicts, parseBackup, type MergeReport } from "./backup";
import { clearTokens } from "./tokens";
import type { AppData, SyncSettings } from "./types";

export const FILE_NAME = "libratamentum.json";
export const POLL_MS = 8_000;
export const POLL_JITTER_MS = 2_000;
export const PUSH_DEBOUNCE_MS = 2_000;
export const MAX_CAS_ATTEMPTS = 3;

const GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth";
const SCOPE = "https://www.googleapis.com/auth/drive.appdata";
const DRIVE_API = "https://www.googleapis.com/drive/v2/files";
const DRIVE_UPLOAD = "https://www.googleapis.com/upload/drive/v2/files";

const AUTH_TOKEN_PATH = "/api/auth/token";
const AUTH_REFRESH_PATH = "/api/auth/refresh";
const AUTH_LOGOUT_PATH = "/api/auth/logout";

/** Kunci sessionStorage untuk verifier PKCE yang menunggu balasan Google. */
export const GOOGLE_OAUTH_KEY = "libratamentum.google.oauth";

const ETAG_KEY = "libratamentum.drive.etag";
const PENDING_KEY = "libratamentum.drive.pending";
/** Status pasif saat sesi Google sudah tidak bisa diperbarui. */
export const GOOGLE_SESSION_EXPIRED_MESSAGE = "Sesi Google habis, tekan Masuk ulang.";

export class SyncError extends Error {}

/** Galat karena backend sesi tidak tersedia atau gagal (jaringan/5xx). */
export class ServiceError extends SyncError {}

/** Client ID publik Google untuk web. Diisi lewat variabel build `VITE_GOOGLE_CLIENT_ID`. */
export function googleClientId(): string {
  const value = (import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined)?.trim() ?? "";
  return value;
}

export function googleRedirectUri(): string {
  return `${window.location.origin}${window.location.pathname}`;
}

/** Pesan galat dari field `error` dan `error_description` Google. Tidak pernah memuat token. */
export function googleErrorMessage(error: string, description?: string): string {
  if (error === "access_denied") return "Izin akun dibatalkan.";
  const detail = description?.trim();
  return detail ? `Google menolak: ${error} (${detail})` : `Google menolak: ${error}.`;
}

/* ---------- Login Google (Authorization Code + PKCE lewat backend) ---------- */

function base64Url(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i += 1) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function randomUrlSafe(byteCount: number): string {
  const bytes = new Uint8Array(byteCount);
  crypto.getRandomValues(bytes);
  return base64Url(bytes);
}

async function pkceChallenge(verifier: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier));
  return base64Url(new Uint8Array(digest));
}

interface GoogleToken {
  accessToken: string;
  expiresAt: number;
}

interface GoogleSessionContext {
  verifier?: unknown;
  state?: unknown;
  redirectUri?: unknown;
}

let googleToken: GoogleToken | null = null;
let loginInFlight: Promise<void> | null = null;
let refreshInFlight: Promise<GoogleToken> | null = null;

function cleanOAuthUrl(): void {
  const params = new URLSearchParams(window.location.search);
  for (const key of [
    "code",
    "state",
    "error",
    "error_description",
    "scope",
    "authuser",
    "prompt",
    "hd",
    "iss",
  ]) {
    params.delete(key);
  }
  const rest = params.toString();
  window.history.replaceState(
    null,
    "",
    `${window.location.pathname}${rest ? `?${rest}` : ""}${window.location.hash}`,
  );
}

async function postAuth(path: string, body?: unknown): Promise<Response> {
  try {
    return await fetch(path, {
      method: "POST",
      credentials: "same-origin",
      cache: "no-store",
      headers:
        body === undefined ? undefined : { "Content-Type": "application/json; charset=utf-8" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ServiceError(
      "Layanan sesi Google tidak bisa dihubungi. Periksa koneksi internet lalu coba lagi.",
    );
  }
}

async function authFailure(response: Response, fallback: string): Promise<SyncError> {
  let message = "";
  try {
    const root = (await response.json()) as { message?: unknown };
    if (typeof root.message === "string" && root.message.trim()) message = root.message.trim();
  } catch {
    // Bukan JSON.
  }
  const text = message || fallback;
  return response.status >= 500 ? new ServiceError(text) : new SyncError(text);
}

function parseSessionResponse(root: unknown): GoogleToken {
  const record = (root ?? {}) as { accessToken?: unknown; expiresAt?: unknown };
  const accessToken = typeof record.accessToken === "string" ? record.accessToken : "";
  if (!accessToken) throw new ServiceError("Server sesi tidak mengirim access token.");
  const expiresAt = Number(record.expiresAt);
  const safeExpires = Number.isFinite(expiresAt) && expiresAt > Date.now() ? expiresAt : Date.now() + 3_600_000;
  return { accessToken, expiresAt: safeExpires };
}

/**
 * Mulai login Google: simpan verifier PKCE di sessionStorage lalu alihkan
 * halaman ke Google. Verifier dan state dipakai saat halaman kembali.
 */
export function beginGoogleLogin(): Promise<void> {
  if (loginInFlight) return loginInFlight;
  const run = (async () => {
    const clientId = googleClientId();
    if (!clientId) throw new SyncError("Client ID Google web belum diisi di konfigurasi build.");
    const verifier = randomUrlSafe(48);
    const state = randomUrlSafe(32);
    const redirectUri = googleRedirectUri();
    sessionStorage.setItem(GOOGLE_OAUTH_KEY, JSON.stringify({ verifier, state, redirectUri }));
    const params = new URLSearchParams({
      client_id: clientId,
      response_type: "code",
      redirect_uri: redirectUri,
      scope: SCOPE,
      access_type: "offline",
      prompt: "consent",
      code_challenge: await pkceChallenge(verifier),
      code_challenge_method: "S256",
      state,
    });
    window.location.href = `${GOOGLE_AUTH_ENDPOINT}?${params.toString()}`;
  })();
  loginInFlight = run.finally(() => {
    loginInFlight = null;
  });
  return loginInFlight;
}

/**
 * Selesaikan pengalihan login Google di halaman ini. Mengirim code + verifier
 * ke `/api/auth/token`; access token disimpan di memori saja.
 * Mengembalikan true bila sesi Google berhasil dibuat.
 */
export async function completeGoogleLogin(): Promise<boolean> {
  let raw: string | null = null;
  try {
    raw = sessionStorage.getItem(GOOGLE_OAUTH_KEY);
  } catch {
    raw = null;
  }
  if (!raw) return false;

  const params = new URLSearchParams(window.location.search);
  const code = params.get("code") ?? "";
  const state = params.get("state") ?? "";
  const oauthError = params.get("error") ?? "";
  const errorDescription = params.get("error_description") ?? "";
  cleanOAuthUrl();
  let saved: GoogleSessionContext = {};
  try {
    saved = JSON.parse(raw) as GoogleSessionContext;
  } catch {
    saved = {};
  }
  try {
    sessionStorage.removeItem(GOOGLE_OAUTH_KEY);
  } catch {
    // Abaikan.
  }
  if (oauthError) {
    console.error("Google menolak permintaan login", {
      error: oauthError,
      error_description: errorDescription,
    });
    throw new SyncError(googleErrorMessage(oauthError, errorDescription));
  }
  if (!code || !state) throw new SyncError("Balasan Google tidak lengkap. Coba masuk lagi.");
  if (typeof saved.state !== "string" || saved.state !== state) {
    throw new SyncError("Balasan peramban tidak cocok. Coba masuk lagi.");
  }
  if (typeof saved.verifier !== "string" || typeof saved.redirectUri !== "string") {
    throw new SyncError("Balasan peramban tidak cocok. Coba masuk lagi.");
  }
  const response = await postAuth(AUTH_TOKEN_PATH, {
    code,
    redirectUri: saved.redirectUri,
    codeVerifier: saved.verifier,
  });
  if (!response.ok) {
    throw await authFailure(response, `Masuk dengan Google gagal (${response.status}).`);
  }
  let token: GoogleToken;
  try {
    token = parseSessionResponse(await response.json());
  } catch (error) {
    if (error instanceof SyncError) throw error;
    throw new SyncError("Balasan server sesi tidak valid.");
  }
  googleToken = token;
  try {
    await clearTokens("google");
  } catch {
    // Salinan lama di IndexedDB tidak dipakai lagi.
  }
  setState({ connected: true, lastError: "", message: "" });
  if (active && deps) void syncInBackground();
  return true;
}

/* ---------- Token (access token di memori, refresh lewat cookie server) ---------- */

async function refreshSessionToken(markExpired: boolean): Promise<GoogleToken> {
  let response: Response;
  try {
    response = await postAuth(AUTH_REFRESH_PATH);
  } catch (error) {
    const failure =
      error instanceof ServiceError
        ? error
        : new ServiceError("Layanan sesi Google tidak bisa dihubungi. Periksa koneksi internet lalu coba lagi.");
    setState({ connected: false, lastError: failure.message, message: failure.message });
    throw failure;
  }
  if (response.status === 401) {
    googleToken = null;
    if (markExpired) {
      setState({
        connected: false,
        lastError: GOOGLE_SESSION_EXPIRED_MESSAGE,
        message: GOOGLE_SESSION_EXPIRED_MESSAGE,
      });
    }
    throw new SyncError(GOOGLE_SESSION_EXPIRED_MESSAGE);
  }
  if (!response.ok) {
    const failure = await authFailure(
      response,
      `Memperbarui sesi Google gagal (${response.status}). Coba lagi.`,
    );
    setState({ connected: false, lastError: failure.message, message: failure.message });
    throw failure;
  }
  try {
    googleToken = parseSessionResponse(await response.json());
    return googleToken;
  } catch (error) {
    const failure =
      error instanceof ServiceError ? error : new ServiceError("Balasan server sesi tidak valid.");
    setState({ connected: false, lastError: failure.message, message: failure.message });
    throw failure;
  }
}

function refreshGoogleToken(markExpired: boolean): Promise<GoogleToken> {
  if (refreshInFlight) return refreshInFlight;
  const run = refreshSessionToken(markExpired);
  refreshInFlight = run.finally(() => {
    refreshInFlight = null;
  });
  return refreshInFlight;
}

async function ensureAccessToken(force = false): Promise<GoogleToken> {
  if (!force && googleToken && googleToken.expiresAt > Date.now() + 30_000) return googleToken;
  return refreshGoogleToken(true);
}

export async function isGoogleConnected(): Promise<boolean> {
  if (googleToken && googleToken.expiresAt > Date.now() + 30_000) return true;
  try {
    await refreshGoogleToken(false);
    return true;
  } catch {
    return false;
  }
}

/** Hanya untuk pengujian: pasang access token di memori tanpa cookie atau pengalihan. */
export function setGoogleTokenForTest(accessToken: string, expiresInSeconds = 3_600): void {
  googleToken = { accessToken, expiresAt: Date.now() + expiresInSeconds * 1_000 };
}

/**
 * Putuskan akun: minta server menghapus cookie sesi, lalu hapus salinan lokal.
 * Izin di Google tidak dicabut supaya perangkat lain dengan akun sama tetap tersambung.
 */
export async function disconnectGoogle(): Promise<void> {
  googleToken = null;
  try {
    await clearTokens("google");
  } catch {
    // Abaikan.
  }
  try {
    await fetch(AUTH_LOGOUT_PATH, {
      method: "POST",
      credentials: "same-origin",
      cache: "no-store",
    });
  } catch {
    // Cookie tetap akan kedaluwarsa; status lokal sudah dibersihkan.
  }
  try {
    localStorage.removeItem(ETAG_KEY);
    localStorage.removeItem(PENDING_KEY);
  } catch {
    // Abaikan.
  }
  setState({ connected: false, pending: false, busy: false, lastError: "", message: "" });
}

async function googleFetch(input: string, init: RequestInit): Promise<Response> {
  const send = (token: string) =>
    fetch(input, {
      ...init,
      headers: { ...(init.headers ?? {}), Authorization: `Bearer ${token}` },
    });
  let token = (await ensureAccessToken(false)).accessToken;
  let response = await send(token);
  if (response.status === 401) {
    // Access token ditolak Drive: minta satu kali token baru lewat cookie sesi.
    token = (await ensureAccessToken(true)).accessToken;
    response = await send(token);
    if (response.status === 401) {
      googleToken = null;
      setState({
        connected: false,
        lastError: GOOGLE_SESSION_EXPIRED_MESSAGE,
        message: GOOGLE_SESSION_EXPIRED_MESSAGE,
      });
      throw new SyncError(GOOGLE_SESSION_EXPIRED_MESSAGE);
    }
  }
  return response;
}

/* ---------- Drive API v2 (berkas kanonik + If-Match) ---------- */

interface RemoteState {
  id: string;
  etag: string;
  text: string;
}

async function listFileIds(): Promise<{ id: string; etag: string; modifiedDate: string }[]> {
  const query = encodeURIComponent(`title='${FILE_NAME}' and trashed=false`);
  const response = await googleFetch(
    `${DRIVE_API}?spaces=appDataFolder&q=${query}&maxResults=20&fields=${encodeURIComponent("items(id,etag,modifiedDate)")}`,
    { cache: "no-store" },
  );
  if (!response.ok) throw new SyncError(`Cari berkas di Google Drive gagal (${response.status}).`);
  const root = (await response.json()) as {
    items?: { id?: string; etag?: string; modifiedDate?: string }[];
  };
  return (root.items ?? [])
    .filter((item): item is { id: string; etag?: string; modifiedDate?: string } =>
      typeof item.id === "string" && item.id.length > 0,
    )
    .map((item) => ({ id: item.id, etag: item.etag ?? "", modifiedDate: item.modifiedDate ?? "" }))
    .sort((a, b) => b.modifiedDate.localeCompare(a.modifiedDate));
}

/** Baca berkas kanonik beserta etag-nya, atau null bila belum ada. */
export async function readRemote(): Promise<RemoteState | null> {
  const files = await listFileIds();
  if (files.length === 0) return null;
  // Urutkan dari modifiedDate terbaru supaya salinan kembar tidak salah dibaca.
  const newest = files[0];
  const response = await googleFetch(`${DRIVE_API}/${newest.id}?alt=media`, { cache: "no-store" });
  if (response.status === 404) return null;
  if (!response.ok) throw new SyncError(`Unduh dari Google Drive gagal (${response.status}).`);
  return { id: newest.id, etag: newest.etag, text: await response.text() };
}

async function deleteFile(id: string): Promise<void> {
  try {
    await googleFetch(`${DRIVE_API}/${id}`, { method: "DELETE" });
  } catch {
    // Salinan lama dibersihkan pada unggahan berikutnya.
  }
}

/** Tulis berkas kanonik. Mengembalikan "ok" atau "conflict" (HTTP 412). */
export async function writeRemote(text: string, current: RemoteState | null): Promise<"ok" | "conflict"> {
  if (current) {
    const response = await googleFetch(`${DRIVE_UPLOAD}/${current.id}?uploadType=media`, {
      method: "PUT",
      headers: { "Content-Type": "application/json; charset=utf-8", "If-Match": current.etag },
      body: text,
    });
    if (response.status === 412) return "conflict";
    if (!response.ok) throw new SyncError(`Unggah ke Google Drive gagal (${response.status}).`);
    // Bersihkan salinan kanonik kembar bila ada.
    const ids = await listFileIds().catch(() => []);
    for (const file of ids) {
      if (file.id !== current.id) await deleteFile(file.id);
    }
    return "ok";
  }
  const boundary = `libratamentum${Date.now()}`;
  const metadata = JSON.stringify({ title: FILE_NAME, parents: [{ id: "appDataFolder" }] });
  const body =
    `--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${metadata}\r\n` +
    `--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${text}\r\n` +
    `--${boundary}--\r\n`;
  const response = await googleFetch(`${DRIVE_UPLOAD}?uploadType=multipart&fields=id`, {
    method: "POST",
    headers: { "Content-Type": `multipart/related; boundary=${boundary}` },
    body,
  });
  if (!response.ok) throw new SyncError(`Unggah ke Google Drive gagal (${response.status}).`);
  // Bersihkan salinan lama bila ada lebih dari satu.
  const ids = await listFileIds();
  const created = (await response.json().catch(() => ({}))) as { id?: string };
  if (created.id) {
    for (const file of ids) {
      if (file.id !== created.id) await deleteFile(file.id);
    }
  }
  return "ok";
}

/* ---------- Status + antrean ---------- */

export interface EngineState {
  busy: boolean;
  connected: boolean;
  pending: boolean;
  lastSyncAt: number;
  lastError: string;
  message: string;
}

export interface EngineDeps {
  getData: () => AppData;
  applySync: (text: string) => MergeReport;
  updateSync: (patch: Partial<SyncSettings>) => void;
  saveSyncBase?: (data: AppData) => void;
}

let state: EngineState = {
  busy: false,
  connected: false,
  pending: false,
  lastSyncAt: 0,
  lastError: "",
  message: "",
};

const listeners = new Set<() => void>();

function setState(patch: Partial<EngineState>) {
  state = { ...state, ...patch };
  listeners.forEach((listener) => listener());
}

export function engineState(): EngineState {
  return state;
}

export function subscribeEngine(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

let deps: EngineDeps | null = null;
let pushTimer: ReturnType<typeof setTimeout> | null = null;
let pollTimer: ReturnType<typeof setTimeout> | null = null;
let running: Promise<void> | null = null;
let active = false;
/** Naik setiap sinkron dimulai atau data cloud diterapkan; balasan polling yang basi dibuang. */
let generation = 0;

function lastEtag(): string {
  try {
    return localStorage.getItem(ETAG_KEY) ?? "";
  } catch {
    return "";
  }
}

function rememberEtag(etag: string) {
  try {
    localStorage.setItem(ETAG_KEY, etag);
  } catch {
    // Abaikan.
  }
}

function readPending(): boolean {
  try {
    return localStorage.getItem(PENDING_KEY) === "1";
  } catch {
    return false;
  }
}

function writePending(on: boolean): void {
  try {
    if (on) localStorage.setItem(PENDING_KEY, "1");
    else localStorage.removeItem(PENDING_KEY);
  } catch {
    // Abaikan: antrean di memori tetap dipakai selama tab ini terbuka.
  }
}

/**
 * Sidik isi yang disinkronkan, tanpa setelan lokal seperti waktu sinkron terakhir.
 * Dipakai untuk tahu apakah data lokal masih berbeda dari berkas cloud walau
 * penanda antrean sempat hilang (misalnya tab dimuat ulang sebelum login pulih).
 */
function contentSignature(data: AppData): string {
  const normalized = parseBackup(exportJson(data));
  return JSON.stringify({
    books: normalized.books,
    chapters: normalized.chapters,
    snapshots: normalized.snapshots,
    daily: normalized.daily,
    tombstones: normalized.tombstones,
    profile: normalized.settings.profile,
    phrases: normalized.settings.phrases,
    dailyGoal: normalized.settings.dailyGoal,
    exportFont: normalized.settings.exportFont,
    portableUpdatedAt: normalized.settings.sync.portableUpdatedAt,
  });
}

/**
 * Tarik bila berubah; bila ada antrean lokal, tulis dengan CAS (412 → ulangi maks 3 kali).
 * Sinkron latar tidak menyentuh busy/message sampai benar-benar ada perubahan data;
 * sinkron yang diminta pengguna selalu menampilkan "Menyinkronkan…" sejak awal.
 */
async function runSync(userInitiated: boolean): Promise<void> {
  if (!deps) return;
  if (running) {
    if (userInitiated) setState({ busy: true, message: "Menyinkronkan…", lastError: "" });
    return running;
  }
  generation += 1;
  running = (async () => {
    const current = deps as EngineDeps;
    let announced = false;
    const announce = () => {
      if (announced) return;
      announced = true;
      setState({ busy: true, message: "Menyinkronkan…", lastError: "" });
    };
    // Pengguna menekan sinkron, atau memang ada antrean lokal yang harus diunggah.
    if (userInitiated || state.pending) announce();
    try {
      if (!state.connected) await refreshConnected();
      const remote = await readRemote();
      let remoteData: AppData | null = null;
      if (remote) {
        remoteData = parseBackup(remote.text);
        if (state.pending || remote.etag !== lastEtag() || !lastEtag()) {
          current.applySync(remote.text);
          rememberEtag(remote.etag);
        }
      }
      const differs = !remoteData || contentSignature(current.getData()) !== contentSignature(remoteData);
      // Antrean berarti ada isi lokal yang belum ada di Drive, jadi isinyalah yang menentukan.
      const hadWork = !remote || differs;
      if (hadWork) {
        announce();
        // Edit yang masuk selama unggahan langsung dikirim di putaran berikutnya.
        let dirty = true;
        for (let round = 0; dirty && round < 3; round += 1) {
          const sent = await pushWithCas(current);
          dirty = contentSignature(current.getData()) !== sent;
        }
        writePending(dirty);
        setState({ pending: dirty });
      } else {
        writePending(false);
        setState({ pending: false });
      }
      // Setiap putaran yang berhasil memperbarui waktu sinkron, termasuk saat
      // tidak ada perubahan, supaya label "Terakhir sinkron …" tetap segar.
      const stamp = Date.now();
      current.updateSync({ lastSyncAt: stamp, lastError: "" });
      setState({ connected: true, lastSyncAt: stamp, lastError: "", message: "Tersinkron." });
    } catch (error) {
      // Tarik latar yang tidak mengubah apa pun tidak boleh mengubah label status,
      // kecuali layanan sesi bermasalah: itu harus terlihat, bukan diam.
      if (userInitiated || announced || error instanceof ServiceError) {
        const message = error instanceof Error ? error.message : "Sinkronisasi gagal.";
        current.updateSync({ lastError: message });
        setState({ lastError: message, message });
      }
    } finally {
      if (announced || state.busy) setState({ busy: false });
      running = null;
    }
  })();
  return running;
}

/** Sinkron yang diminta pengguna (tombol Sinkronkan). */
export function syncNow(): Promise<void> {
  return runSync(true);
}

/** Sinkron latar (polling/pemicu otomatis) yang diam bila tidak ada perubahan. */
export function syncInBackground(): Promise<void> {
  return runSync(false);
}

async function pushWithCas(current: EngineDeps): Promise<string> {
  for (let attempt = 1; attempt <= MAX_CAS_ATTEMPTS; attempt += 1) {
    const remote = await readRemote();
    if (remote) {
      current.applySync(remote.text);
    }
    const data = current.getData();
    const sent = contentSignature(data);
    const text = exportJson(data);
    const result = await writeRemote(text, remote);
    if (result === "ok") {
      current.saveSyncBase?.(data);
      const fresh = await readRemote().catch(() => null);
      if (fresh) rememberEtag(fresh.etag);
      return sent;
    }
    // 412: sisi lain menulis lebih dulu. Ulangi tarik → gabung → tulis.
  }
  throw new SyncError("Berkas di Google Drive sering berubah. Coba lagi sebentar.");
}

async function refreshConnected(): Promise<void> {
  if (googleToken && googleToken.expiresAt > Date.now() + 30_000) {
    setState({ connected: true, message: "" });
    return;
  }
  await ensureAccessToken(false);
  setState({ connected: true, lastError: "", message: "" });
}

/**
 * Tandai ada perubahan lokal; unggah setelah jeda 2 detik. Penanda disimpan di
 * localStorage supaya perubahan tidak hilang bila mesin belum aktif (misalnya
 * tab baru dimuat sebelum sesi pulih).
 */
export function markLocalChange(): void {
  writePending(true);
  setState({ pending: true });
  if (!active) return;
  if (pushTimer) clearTimeout(pushTimer);
  pushTimer = setTimeout(() => {
    pushTimer = null;
    if (typeof document !== "undefined" && document.visibilityState === "hidden") return;
    // Bila unggahan sedang berjalan, periksa lagi sesudahnya supaya perubahan baru ikut terkirim.
    if (running) void running.catch(() => {}).then(() => syncInBackground());
    else void syncInBackground();
  }, PUSH_DEBOUNCE_MS);
}

/** Unggah segera bila ada antrean (dipakai saat tab disembunyikan). */
export function flushPending(): void {
  if (!active || !state.pending) return;
  if (pushTimer) {
    clearTimeout(pushTimer);
    pushTimer = null;
  }
  void syncInBackground();
}

/** Tarik saja (polling): unduh hanya bila etag berubah. */
export async function pollOnce(): Promise<void> {
  if (!active || !deps) return;
  if (typeof document !== "undefined" && document.visibilityState !== "visible") return;
  if (typeof navigator !== "undefined" && navigator.onLine === false) return;
  if (running) return;
  const current = deps;
  try {
    const seen = generation;
    const remote = await readRemote();
    // Sinkron lain sempat berjalan selama menunggu: balasan ini basi.
    if (running || generation !== seen) return;
    if (!remote) {
      void syncInBackground();
      return;
    }
    if (state.pending) {
      void syncInBackground();
      return;
    }
    if (remote.etag === lastEtag() && lastEtag()) {
      const stamp = Date.now();
      current.updateSync({ lastSyncAt: stamp, lastError: "" });
      setState({ connected: true, lastSyncAt: stamp, lastError: "", message: "Tersinkron." });
      return;
    }
    generation += 1;
    const report = current.applySync(remote.text);
    rememberEtag(remote.etag);
    const stamp = Date.now();
    if (report.changed) {
      setState({ busy: true, message: "Menyinkronkan…", lastError: "" });
      current.updateSync({ lastSyncAt: stamp, lastError: "" });
      setState({ connected: true, lastSyncAt: stamp, message: "Tersinkron.", busy: false, lastError: "" });
    } else {
      current.updateSync({ lastSyncAt: stamp, lastError: "" });
      setState({ connected: true, lastSyncAt: stamp, message: "Tersinkron.", lastError: "" });
    }
  } catch (error) {
    const message = error instanceof Error ? error.message : "Sinkronisasi gagal.";
    if (message === GOOGLE_SESSION_EXPIRED_MESSAGE) {
      setState({ connected: false, lastError: message });
    } else {
      current.updateSync({ lastError: message });
      setState({ lastError: message });
    }
  }
}

function schedulePoll() {
  if (!active) return;
  if (pollTimer) clearTimeout(pollTimer);
  const delay = POLL_MS + Math.floor(Math.random() * POLL_JITTER_MS);
  pollTimer = setTimeout(() => {
    pollTimer = null;
    void pollOnce().finally(schedulePoll);
  }, delay);
}

const onVisible = () => {
  if (document.visibilityState === "hidden") flushPending();
  else void pollOnce();
};
const onOnline = () => {
  void syncInBackground();
};

/** Mulai mesin sinkronisasi. Mengembalikan fungsi berhenti. */
export function startEngine(next: EngineDeps): () => void {
  deps = next;
  active = true;
  if (readPending()) setState({ pending: true });
  void refreshConnected()
    .then(() => {
      if (typeof document !== "undefined" && document.visibilityState !== "visible") {
        return undefined;
      }
      return syncInBackground();
    })
    .catch(() => undefined);
  schedulePoll();
  if (typeof document !== "undefined") document.addEventListener("visibilitychange", onVisible);
  if (typeof window !== "undefined") window.addEventListener("online", onOnline);
  return () => {
    active = false;
    if (pollTimer) clearTimeout(pollTimer);
    if (pushTimer) clearTimeout(pushTimer);
    pollTimer = null;
    pushTimer = null;
    if (typeof document !== "undefined") document.removeEventListener("visibilitychange", onVisible);
    if (typeof window !== "undefined") window.removeEventListener("online", onOnline);
  };
}

/** Kembalikan mesin ke keadaan awal. Hanya untuk pengujian. */
export function resetEngineForTest(): void {
  if (pushTimer) clearTimeout(pushTimer);
  if (pollTimer) clearTimeout(pollTimer);
  pushTimer = null;
  pollTimer = null;
  running = null;
  active = false;
  deps = null;
  generation = 0;
  googleToken = null;
  loginInFlight = null;
  refreshInFlight = null;
  state = { busy: false, connected: false, pending: false, lastSyncAt: 0, lastError: "", message: "" };
  listeners.clear();
}

/** Gabungkan data lokal dan teks remote tanpa menyentuh jaringan (untuk uji). */
export function mergeText(local: AppData, text: string): AppData {
  return mergeDataWithConflicts(local, parseBackup(text)).data;
}
