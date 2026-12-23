/**
 * Mesin sinkronisasi web untuk Google Drive (Tahap 4 rilis 1.5.0).
 *
 * - Login Google Identity Services (token model) dengan client_id publik dari
 *   `VITE_GOOGLE_CLIENT_ID`. Client Web Google menolak penukaran kode tanpa
 *   client_secret, dan secret tidak boleh ada di web.
 * - Token disimpan di IndexedDB (`tokens.ts`) dan dipulihkan saat tab dibuka
 *   lagi. Bila token kedaluwarsa, mesin hanya menampilkan status pasif
 *   "Sesi Google habis, tekan Masuk ulang." tanpa memanggil GIS otomatis.
 *   Sambung ulang hanya terjadi lewat aksi pengguna (tombol Masuk/Masuk ulang).
 * - Token tidak pernah masuk `libratamentum.v1` maupun ekspor JSON.
 * - Berkas kanonik `libratamentum.json` di `appDataFolder` lewat Drive API v2
 *   supaya `If-Match` ditegakkan (412 → tarik, gabung, tulis ulang, maks 3 kali).
 * - Tarik tiap 8 detik (dengan jeda acak kecil) selama tab terlihat dan online.
 * - Perubahan lokal diantrekan dan diunggah setelah jeda 2 detik.
 */

import { exportJson, mergeDataWithConflicts, parseBackup, type MergeReport } from "./backup";
import { clearTokens, readTokens, saveTokens } from "./tokens";
import type { AppData, SyncSettings } from "./types";

export const FILE_NAME = "libratamentum.json";
export const POLL_MS = 8_000;
export const POLL_JITTER_MS = 2_000;
export const PUSH_DEBOUNCE_MS = 2_000;
export const MAX_CAS_ATTEMPTS = 3;
const SILENT_REFRESH_TIMEOUT_MS = 12_000;
const SILENT_REFRESH_COOLDOWN_MS = 60_000;

const GIS_SCRIPT = "https://accounts.google.com/gsi/client";
const SCOPE = "https://www.googleapis.com/auth/drive.appdata";
const DRIVE_API = "https://www.googleapis.com/drive/v2/files";
const DRIVE_UPLOAD = "https://www.googleapis.com/upload/drive/v2/files";

const ETAG_KEY = "libratamentum.drive.etag";
const PENDING_KEY = "libratamentum.drive.pending";
const LOGIN_TIMEOUT_MS = 300_000;
/** Status pasif saat token tersimpan sudah kedaluwarsa. */
export const GOOGLE_SESSION_EXPIRED_MESSAGE = "Sesi Google habis, tekan Masuk ulang.";

export class SyncError extends Error {}

/** Client ID publik Google untuk web. Diisi lewat variabel build `VITE_GOOGLE_CLIENT_ID`. */
export function googleClientId(): string {
  const value = (import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined)?.trim() ?? "";
  return value;
}

export function googleRedirectUri(): string {
  return `${window.location.origin}${window.location.pathname}`;
}

/* ---------- Login Google (Google Identity Services, token model) ---------- */

interface GoogleToken {
  accessToken: string;
  expiresAt: number;
}

interface GoogleTokenResponse {
  access_token?: string;
  expires_in?: number | string;
  error?: string;
  error_description?: string;
  type?: string;
}

interface GoogleTokenClient {
  requestAccessToken: (overrides?: { prompt?: string }) => void;
}

interface GoogleOAuth2 {
  initTokenClient: (config: {
    client_id: string;
    scope: string;
    callback: (response: GoogleTokenResponse) => void;
    error_callback?: (error: GoogleTokenResponse) => void;
  }) => GoogleTokenClient;
}

interface GoogleGlobal {
  accounts?: { oauth2?: GoogleOAuth2 };
}

function gisOauth2(): GoogleOAuth2 | null {
  if (typeof window === "undefined") return null;
  return (window as unknown as { google?: GoogleGlobal }).google?.accounts?.oauth2 ?? null;
}

let gisLoading: Promise<GoogleOAuth2> | null = null;

/** Muat skrip Google Identity Services sekali saja. */
function loadGis(): Promise<GoogleOAuth2> {
  const ready = gisOauth2();
  if (ready) return Promise.resolve(ready);
  if (gisLoading) return gisLoading;
  gisLoading = new Promise<GoogleOAuth2>((resolve, reject) => {
    if (
      typeof document === "undefined" ||
      !document.head ||
      typeof document.createElement !== "function"
    ) {
      reject(new SyncError("Skrip Google Identity Services tidak bisa dimuat."));
      return;
    }
    const script = document.createElement("script");
    script.src = GIS_SCRIPT;
    script.async = true;
    script.defer = true;
    script.onload = () => {
      const oauth2 = gisOauth2();
      if (oauth2) resolve(oauth2);
      else reject(new SyncError("Skrip Google Identity Services tidak berisi oauth2."));
    };
    script.onerror = () =>
      reject(new SyncError("Skrip Google Identity Services gagal dimuat. Periksa internet lalu coba lagi."));
    document.head.appendChild(script);
  }).catch((error) => {
    gisLoading = null;
    throw error;
  });
  return gisLoading;
}

/** Pesan galat dari field `error` dan `error_description` Google. Tidak pernah memuat token. */
export function googleErrorMessage(error: string, description?: string): string {
  if (error === "access_denied") return "Izin akun dibatalkan.";
  const detail = description?.trim();
  return detail ? `Google menolak: ${error} (${detail})` : `Google menolak: ${error}.`;
}

function failGoogle(response: GoogleTokenResponse, fallback: string): SyncError {
  const error = response.error || response.type || fallback;
  const description = response.error_description;
  console.error("Google menolak permintaan login", { error, error_description: description ?? "" });
  return new SyncError(googleErrorMessage(error, description));
}

/**
 * Access token disimpan di IndexedDB (`tokens.ts`), tidak pernah masuk
 * `libratamentum.v1` atau ekspor JSON. Saat tab dimuat ulang token dibaca lagi;
 * bila kedaluwarsa, mesin mencoba meminta token baru secara senyap dari sesi
 * Google yang masih aktif.
 */
let googleToken: GoogleToken | null = null;
let tokenLoaded = false;
let loginInFlight: Promise<void> | null = null;
let silentRefreshInFlight: Promise<GoogleToken | null> | null = null;
let lastSilentRefreshAt = 0;

async function loadStoredToken(): Promise<GoogleToken | null> {
  if (googleToken) return googleToken;
  if (tokenLoaded) return null;
  tokenLoaded = true;
  try {
    const stored = await readTokens("google");
    if (stored && stored.accessToken) {
      googleToken = { accessToken: stored.accessToken, expiresAt: stored.expiresAt };
    }
  } catch {
    // IndexedDB tidak tersedia: anggap belum ada token tersimpan.
  }
  return googleToken;
}

async function storeToken(token: GoogleToken): Promise<void> {
  googleToken = token;
  tokenLoaded = true;
  try {
    await saveTokens("google", {
      accessToken: token.accessToken,
      refreshToken: "",
      expiresAt: token.expiresAt,
    });
  } catch {
    // Token tetap hidup di memori tab ini walau IndexedDB diblokir.
  }
}

/** Minta token lewat GIS. Hanya dipanggil dari aksi pengguna (tombol Masuk/Masuk ulang). */
function requestToken(prompt: string, timeoutMs: number): Promise<GoogleToken> {
  return (async () => {
    const clientId = googleClientId();
    if (!clientId) throw new SyncError("Client ID Google web belum diisi di konfigurasi build.");
    const oauth2 = await loadGis();
    return new Promise<GoogleToken>((resolve, reject) => {
      let done = false;
      const timer = setTimeout(() => {
        if (done) return;
        done = true;
        reject(new SyncError("Waktu menunggu izin Google habis. Coba lagi."));
      }, timeoutMs);
      const settle = (fn: () => void) => {
        if (done) return;
        done = true;
        clearTimeout(timer);
        fn();
      };
      const client = oauth2.initTokenClient({
        client_id: clientId,
        scope: SCOPE,
        callback: (response) => {
          if (response.error || response.type) {
            settle(() => reject(failGoogle(response, "token_error")));
            return;
          }
          const accessToken = typeof response.access_token === "string" ? response.access_token : "";
          if (!accessToken) {
            settle(() => reject(new SyncError("Google tidak mengirim token akses.")));
            return;
          }
          const seconds = Math.min(86_400, Math.max(60, Number(response.expires_in) || 3_600));
          settle(() => resolve({ accessToken, expiresAt: Date.now() + seconds * 1_000 }));
        },
        error_callback: (error) => {
          settle(() => reject(failGoogle(error, "popup_error")));
        },
      });
      client.requestAccessToken({ prompt });
    });
  })();
}

/**
 * Coba perbarui access token secara senyap memakai sesi Google yang masih ada.
 * Tidak menampilkan prompt izin; bila gagal, mesin menampilkan status pasif.
 */
async function trySilentRefresh(): Promise<GoogleToken | null> {
  if (silentRefreshInFlight) return silentRefreshInFlight;
  if (typeof window === "undefined" || !googleClientId()) return null;
  const now = Date.now();
  if (now - lastSilentRefreshAt < SILENT_REFRESH_COOLDOWN_MS) return null;
  lastSilentRefreshAt = now;
  const run = (async () => {
    try {
      const token = await requestToken("", SILENT_REFRESH_TIMEOUT_MS);
      await storeToken(token);
      setState({ connected: true, lastError: "", message: "" });
      return token;
    } catch {
      return null;
    }
  })().finally(() => {
    silentRefreshInFlight = null;
  });
  silentRefreshInFlight = run;
  return run;
}

/**
 * Minta access token lewat Google Identity Services (token model).
 * Satu permintaan berjalan dalam satu waktu; panggilan ganda memakai janji yang sama.
 */
export function beginGoogleLogin(): Promise<void> {
  if (loginInFlight) return loginInFlight;
  const run = (async () => {
    const token = await requestToken("consent", LOGIN_TIMEOUT_MS);
    await storeToken(token);
    lastSilentRefreshAt = Date.now();
    setState({ connected: true, lastError: "" });
  })();
  loginInFlight = run.finally(() => {
    loginInFlight = null;
  });
  return loginInFlight;
}

/* ---------- Token ---------- */

/**
 * Tandai sesi habis secara pasif: tidak memanggil GIS, tidak membuka UI.
 * Pengguna menyambung ulang hanya dengan menekan tombol Masuk/Masuk ulang.
 */
async function expireGoogleToken(token: GoogleToken): Promise<SyncError> {
  setState({ connected: false, message: GOOGLE_SESSION_EXPIRED_MESSAGE });
  await storeToken({ accessToken: token.accessToken, expiresAt: Date.now() - 1 });
  return new SyncError(GOOGLE_SESSION_EXPIRED_MESSAGE);
}

export async function isGoogleConnected(): Promise<boolean> {
  const token = await loadStoredToken();
  return Boolean(token && token.expiresAt > Date.now() + 30_000);
}

async function googleAccessToken(): Promise<string> {
  const token = await loadStoredToken();
  if (token && token.expiresAt > Date.now() + 30_000) return token.accessToken;
  if (token) {
    const refreshed = await trySilentRefresh();
    if (refreshed && refreshed.expiresAt > Date.now() + 30_000) return refreshed.accessToken;
    throw await expireGoogleToken(refreshed ?? token);
  }
  setState({ connected: false });
  throw new SyncError("Akun Google belum tersambung. Tekan Masuk dengan Google.");
}

/** Hanya untuk pengujian: pasang token Google tanpa popup GIS dan simpan ke IndexedDB. */
export function setGoogleTokenForTest(accessToken: string, expiresInSeconds = 3_600): void {
  googleToken = { accessToken, expiresAt: Date.now() + expiresInSeconds * 1_000 };
  tokenLoaded = true;
  void saveTokens("google", {
    accessToken,
    refreshToken: "",
    expiresAt: googleToken.expiresAt,
  });
}

/**
 * Putuskan akun hanya di perangkat ini: hapus salinan lokal tanpa mencabut izin
 * di Google, supaya perangkat lain dengan akun yang sama tetap tersambung.
 */
export async function disconnectGoogle(): Promise<void> {
  googleToken = null;
  tokenLoaded = true;
  lastSilentRefreshAt = 0;
  await clearTokens("google");
  try {
    localStorage.removeItem(ETAG_KEY);
    localStorage.removeItem(PENDING_KEY);
  } catch {
    // Abaikan.
  }
  setState({ connected: false, pending: false, busy: false, lastError: "", message: "" });
}

async function googleFetch(input: string, init: RequestInit): Promise<Response> {
  const token = await googleAccessToken();
  const response = await fetch(input, {
    ...init,
    headers: { ...(init.headers ?? {}), Authorization: `Bearer ${token}` },
  });
  if (response.status === 401) {
    const stored = await loadStoredToken();
    if (stored) throw await expireGoogleToken(stored);
    setState({ connected: false });
    throw new SyncError(GOOGLE_SESSION_EXPIRED_MESSAGE);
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
/** Waktu terakhir mesin sendiri mengubah data; perubahan dalam 2 detik tidak dianggap perubahan pengguna. */
let lastEngineWriteAt = 0;

function markEngineWrite() {
  lastEngineWriteAt = Date.now();
}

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
      let changed = false;
      let remoteData: AppData | null = null;
      if (remote) {
        remoteData = parseBackup(remote.text);
        if (state.pending || remote.etag !== lastEtag() || !lastEtag()) {
          markEngineWrite();
          const report = current.applySync(remote.text);
          changed = report.changed;
          rememberEtag(remote.etag);
        }
      }
      const differs = !remoteData || contentSignature(current.getData()) !== contentSignature(remoteData);
      const hadWork = !remote || state.pending || changed || differs;
      if (hadWork) {
        announce();
        await pushWithCas(current);
        writePending(false);
        setState({ pending: false });
      }
      // Setiap putaran yang berhasil memperbarui waktu sinkron, termasuk saat
      // tidak ada perubahan, supaya label "Terakhir sinkron …" tetap segar.
      const stamp = Date.now();
      current.updateSync({ lastSyncAt: stamp, lastError: "" });
      setState({ connected: true, lastSyncAt: stamp, lastError: "", message: "Tersinkron." });
    } catch (error) {
      // Tarik latar yang tidak mengubah apa pun tidak boleh mengubah label status.
      if (userInitiated || announced) {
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

async function pushWithCas(current: EngineDeps): Promise<void> {
  for (let attempt = 1; attempt <= MAX_CAS_ATTEMPTS; attempt += 1) {
    const remote = await readRemote();
    if (remote) {
      markEngineWrite();
      current.applySync(remote.text);
    }
    const text = exportJson(current.getData());
    const result = await writeRemote(text, remote);
    if (result === "ok") {
      const fresh = await readRemote().catch(() => null);
      if (fresh) rememberEtag(fresh.etag);
      return;
    }
    // 412: sisi lain menulis lebih dulu. Ulangi tarik → gabung → tulis.
  }
  throw new SyncError("Berkas di Google Drive sering berubah. Coba lagi sebentar.");
}

async function refreshConnected(): Promise<void> {
  const token = await loadStoredToken();
  if (token && token.expiresAt > Date.now() + 30_000) {
    setState({ connected: true, message: "" });
    return;
  }
  if (token) {
    const refreshed = await trySilentRefresh();
    if (refreshed && refreshed.expiresAt > Date.now() + 30_000) {
      setState({ connected: true, message: "", lastError: "" });
      return;
    }
    setState({ connected: false, message: GOOGLE_SESSION_EXPIRED_MESSAGE });
    throw new SyncError(GOOGLE_SESSION_EXPIRED_MESSAGE);
  }
  setState({ connected: false, message: "" });
  throw new SyncError("Akun Google belum tersambung. Tekan Masuk dengan Google.");
}

/**
 * Tandai ada perubahan lokal; unggah setelah jeda 2 detik. Penanda disimpan di
 * localStorage supaya perubahan tidak hilang bila mesin belum aktif (misalnya
 * tab baru dimuat sebelum sesi pulih).
 */
export function markLocalChange(): void {
  if (Date.now() - lastEngineWriteAt < 2_000) return;
  writePending(true);
  setState({ pending: true });
  if (!active) return;
  if (pushTimer) clearTimeout(pushTimer);
  pushTimer = setTimeout(() => {
    pushTimer = null;
    if (typeof document !== "undefined" && document.visibilityState === "hidden") return;
    void syncInBackground();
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
  try {
    const current = deps;
    const remote = await readRemote();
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
    markEngineWrite();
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
  } catch {
    // Galat jaringan saat polling latar diabaikan; coba lagi di putaran berikutnya.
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
  lastEngineWriteAt = 0;
  googleToken = null;
  tokenLoaded = false;
  loginInFlight = null;
  gisLoading = null;
  silentRefreshInFlight = null;
  lastSilentRefreshAt = 0;
  state = { busy: false, connected: false, pending: false, lastSyncAt: 0, lastError: "", message: "" };
  listeners.clear();
}

/** Gabungkan data lokal dan teks remote tanpa menyentuh jaringan (untuk uji). */
export function mergeText(local: AppData, text: string): AppData {
  return mergeDataWithConflicts(local, parseBackup(text)).data;
}
