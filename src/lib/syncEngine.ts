/**
 * Mesin sinkronisasi web untuk Google Drive (Tahap 4 rilis 1.5.0).
 *
 * - Login Authorization Code + PKCE tanpa client secret (client_id publik dari
 *   `VITE_GOOGLE_CLIENT_ID`).
 * - Token akses disimpan di IndexedDB (`tokens.ts`), bukan di `libratamentum.v1`.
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

const AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth";
const TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token";
const REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke";
const SCOPE = "https://www.googleapis.com/auth/drive.appdata";
const DRIVE_API = "https://www.googleapis.com/drive/v2/files";
const DRIVE_UPLOAD = "https://www.googleapis.com/upload/drive/v2/files";

const OAUTH_PENDING = "libratamentum.oauth.google";
const ETAG_KEY = "libratamentum.drive.etag";

export class SyncError extends Error {}

/** Client ID publik Google untuk web. Diisi lewat variabel build `VITE_GOOGLE_CLIENT_ID`. */
export function googleClientId(): string {
  const value = (import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined)?.trim() ?? "";
  return value;
}

export function googleRedirectUri(): string {
  return `${window.location.origin}${window.location.pathname}`;
}

function base64Url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function randomToken(): string {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  return base64Url(bytes);
}

async function codeChallenge(verifier: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier));
  return base64Url(new Uint8Array(digest));
}

/* ---------- Login Google (PKCE tanpa secret) ---------- */

export async function beginGoogleLogin(): Promise<void> {
  const clientId = googleClientId();
  if (!clientId) throw new SyncError("Client ID Google web belum diisi di konfigurasi build.");
  const verifier = randomToken();
  const state = randomToken();
  const redirectUri = googleRedirectUri();
  sessionStorage.setItem(OAUTH_PENDING, JSON.stringify({ verifier, state, redirectUri }));
  const params = new URLSearchParams({
    client_id: clientId,
    response_type: "code",
    redirect_uri: redirectUri,
    code_challenge: await codeChallenge(verifier),
    code_challenge_method: "S256",
    state,
    scope: SCOPE,
    access_type: "offline",
    prompt: "consent",
  });
  window.location.href = `${AUTH_ENDPOINT}?${params.toString()}`;
}

export function hasPendingGoogleLogin(): boolean {
  if (typeof window === "undefined") return false;
  const params = new URLSearchParams(window.location.search);
  const answer = params.get("code") || params.get("error");
  return Boolean(answer && sessionStorage.getItem(OAUTH_PENDING));
}

interface TokenResponse {
  access_token?: string;
  refresh_token?: string;
  expires_in?: number;
}

function parseTokenResponse(root: TokenResponse) {
  const accessToken = typeof root.access_token === "string" ? root.access_token : "";
  if (!accessToken) throw new SyncError("Google tidak mengirim token akses.");
  const refreshToken = typeof root.refresh_token === "string" ? root.refresh_token : "";
  const seconds = Math.min(86_400, Math.max(60, Number(root.expires_in) || 3_600));
  return { accessToken, refreshToken, expiresAt: Date.now() + seconds * 1_000 };
}

/** Selesaikan pengalihan Google di halaman ini. Mengembalikan true bila berhasil. */
export async function completeGoogleLogin(): Promise<boolean> {
  const params = new URLSearchParams(window.location.search);
  const code = params.get("code");
  const state = params.get("state");
  const denied = params.get("error");
  const raw = sessionStorage.getItem(OAUTH_PENDING);
  const cleanUrl = () => {
    params.delete("code");
    params.delete("state");
    params.delete("error");
    params.delete("error_description");
    params.delete("scope");
    params.delete("authuser");
    params.delete("prompt");
    const rest = params.toString();
    window.history.replaceState(null, "", `${window.location.pathname}${rest ? `?${rest}` : ""}${window.location.hash}`);
  };
  if (!raw) {
    if (code || denied) cleanUrl();
    if (denied) throw new SyncError(loginErrorMessage(denied));
    return false;
  }
  sessionStorage.removeItem(OAUTH_PENDING);
  cleanUrl();
  if (denied) throw new SyncError(loginErrorMessage(denied));
  const saved = JSON.parse(raw) as { verifier: string; state: string; redirectUri: string };
  if (!code || !state || saved.state !== state) throw new SyncError("Balasan peramban tidak cocok. Coba masuk lagi.");
  const clientId = googleClientId();
  if (!clientId) throw new SyncError("Client ID Google web belum diisi di konfigurasi build.");
  const fields = new URLSearchParams({
    grant_type: "authorization_code",
    code,
    client_id: clientId,
    redirect_uri: saved.redirectUri,
    code_verifier: saved.verifier,
  });
  const response = await fetch(TOKEN_ENDPOINT, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: fields.toString(),
  });
  if (!response.ok) throw new SyncError(`Sambungan Google ditolak (${response.status}).`);
  const tokens = parseTokenResponse((await response.json()) as TokenResponse);
  if (!tokens.refreshToken) throw new SyncError("Google tidak mengirim refresh token. Cabut akses aplikasi lalu coba lagi.");
  await saveTokens("google", tokens);
  return true;
}

function loginErrorMessage(error: string): string {
  return error === "access_denied" ? "Izin akun dibatalkan." : `Google menolak: ${error}.`;
}

/* ---------- Token ---------- */

export async function isGoogleConnected(): Promise<boolean> {
  const tokens = await readTokens("google");
  return Boolean(tokens && tokens.refreshToken);
}

async function googleAccessToken(force: boolean): Promise<string> {
  const tokens = await readTokens("google");
  if (!tokens) throw new SyncError("Akun Google belum tersambung. Tekan Masuk dengan Google.");
  if (!force && tokens.accessToken && tokens.expiresAt > Date.now() + 60_000) return tokens.accessToken;
  const clientId = googleClientId();
  if (!clientId) throw new SyncError("Client ID Google web belum diisi di konfigurasi build.");
  if (!tokens.refreshToken) throw new SyncError("Sesi Google habis. Tekan Masuk ulang.");
  const fields = new URLSearchParams({
    grant_type: "refresh_token",
    refresh_token: tokens.refreshToken,
    client_id: clientId,
  });
  const response = await fetch(TOKEN_ENDPOINT, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: fields.toString(),
  });
  if (!response.ok) {
    throw new SyncError("Token Google tidak bisa diperbarui. Tekan Masuk ulang.");
  }
  const fresh = parseTokenResponse((await response.json()) as TokenResponse);
  await saveTokens("google", {
    accessToken: fresh.accessToken,
    refreshToken: fresh.refreshToken || tokens.refreshToken,
    expiresAt: fresh.expiresAt,
  });
  return fresh.accessToken;
}

/** Putuskan akun: cabut token di Google lalu hapus salinan lokal. */
export async function disconnectGoogle(): Promise<void> {
  const tokens = await readTokens("google");
  const token = tokens?.refreshToken || tokens?.accessToken;
  await clearTokens("google");
  try {
    localStorage.removeItem(ETAG_KEY);
  } catch {
    // Abaikan.
  }
  if (token) {
    try {
      await fetch(`${REVOKE_ENDPOINT}?token=${encodeURIComponent(token)}`, { method: "POST" });
    } catch {
      // Cabut token bersifat upaya terbaik; salinan lokal tetap sudah dihapus.
    }
  }
}

async function googleFetch(input: string, init: RequestInit): Promise<Response> {
  let token = await googleAccessToken(false);
  let response = await fetch(input, {
    ...init,
    headers: { ...(init.headers ?? {}), Authorization: `Bearer ${token}` },
  });
  if (response.status === 401) {
    token = await googleAccessToken(true);
    response = await fetch(input, {
      ...init,
      headers: { ...(init.headers ?? {}), Authorization: `Bearer ${token}` },
    });
  }
  return response;
}

/* ---------- Drive API v2 (berkas kanonik + If-Match) ---------- */

interface RemoteState {
  id: string;
  etag: string;
  text: string;
}

async function listFileIds(): Promise<{ id: string; etag: string }[]> {
  const query = encodeURIComponent(`title='${FILE_NAME}' and trashed=false`);
  const response = await googleFetch(
    `${DRIVE_API}?spaces=appDataFolder&q=${query}&maxResults=20&fields=${encodeURIComponent("items(id,etag,modifiedDate)")}`,
    { cache: "no-store" },
  );
  if (!response.ok) throw new SyncError(`Cari berkas di Google Drive gagal (${response.status}).`);
  const root = (await response.json()) as { items?: { id?: string; etag?: string }[] };
  return (root.items ?? [])
    .filter((item): item is { id: string; etag?: string } => typeof item.id === "string" && item.id.length > 0)
    .map((item) => ({ id: item.id, etag: item.etag ?? "" }));
}

/** Baca berkas kanonik beserta etag-nya, atau null bila belum ada. */
export async function readRemote(): Promise<RemoteState | null> {
  const files = await listFileIds();
  if (files.length === 0) return null;
  const newest = files[0];
  const response = await googleFetch(`${DRIVE_API}/${newest.id}?alt=media`, { cache: "no-store" });
  if (response.status === 404) return null;
  if (!response.ok) throw new SyncError(`Unduh dari Google Drive gagal (${response.status}).`);
  return { id: newest.id, etag: newest.etag, text: await response.text() };
}

async function deleteFile(id: string): Promise<void> {
  try {
    const response = await googleFetch(`${DRIVE_API}/${id}`, { method: "DELETE" });
    if (response.status === 401) {
      const token = await googleAccessToken(true);
      await fetch(`${DRIVE_API}/${id}`, { method: "DELETE", headers: { Authorization: `Bearer ${token}` } });
    }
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
  for (const file of ids) {
    if (file.id !== created.id) await deleteFile(file.id);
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

/** Tarik bila berubah; bila ada antrean lokal, tulis dengan CAS (412 → ulangi maks 3 kali). */
export async function syncNow(): Promise<void> {
  if (!deps) return;
  if (running) return running;
  running = (async () => {
    const current = deps as EngineDeps;
    setState({ busy: true, message: "Menyinkronkan…", lastError: "" });
    try {
      if (!state.connected) await refreshConnected();
      const remote = await readRemote();
      let changed = false;
      if (remote && (state.pending || remote.etag !== lastEtag() || !lastEtag())) {
        markEngineWrite();
        const report = current.applySync(remote.text);
        changed = report.changed;
        rememberEtag(remote.etag);
      }
      if (state.pending || changed || !remote) {
        await pushWithCas(current);
        setState({ pending: false });
      }
      const stamp = Date.now();
      current.updateSync({ lastSyncAt: stamp, lastError: "" });
      setState({ lastSyncAt: stamp, message: "Tersinkron." });
    } catch (error) {
      const message = error instanceof Error ? error.message : "Sinkronisasi gagal.";
      current.updateSync({ lastError: message });
      setState({ lastError: message, message });
    } finally {
      setState({ busy: false });
      running = null;
    }
  })();
  return running;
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
  let connected = false;
  try {
    connected = await isGoogleConnected();
  } catch {
    connected = false;
  }
  setState({ connected });
  if (!connected) throw new SyncError("Akun Google belum tersambung. Tekan Masuk dengan Google.");
}

/** Tandai ada perubahan lokal; unggah setelah jeda 2 detik. */
export function markLocalChange(): void {
  if (!active) return;
  if (Date.now() - lastEngineWriteAt < 2_000) return;
  setState({ pending: true });
  if (pushTimer) clearTimeout(pushTimer);
  pushTimer = setTimeout(() => {
    pushTimer = null;
    if (typeof document !== "undefined" && document.visibilityState === "hidden") return;
    void syncNow();
  }, PUSH_DEBOUNCE_MS);
}

/** Unggah segera bila ada antrean (dipakai saat tab disembunyikan). */
export function flushPending(): void {
  if (!active || !state.pending) return;
  if (pushTimer) {
    clearTimeout(pushTimer);
    pushTimer = null;
  }
  void syncNow();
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
    if (!remote) return;
    if (state.pending) {
      void syncNow();
      return;
    }
    if (remote.etag === lastEtag() && lastEtag()) return;
    markEngineWrite();
    const report = current.applySync(remote.text);
    rememberEtag(remote.etag);
    const stamp = Date.now();
    if (report.changed) {
      current.updateSync({ lastSyncAt: stamp, lastError: "" });
      setState({ lastSyncAt: stamp, message: "Perubahan baru digabung." });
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
  void syncNow();
};

/** Mulai mesin sinkronisasi. Mengembalikan fungsi berhenti. */
export function startEngine(next: EngineDeps): () => void {
  deps = next;
  active = true;
  void refreshConnected().catch(() => undefined);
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
  state = { busy: false, connected: false, pending: false, lastSyncAt: 0, lastError: "", message: "" };
  listeners.clear();
}

/** Gabungkan data lokal dan teks remote tanpa menyentuh jaringan (untuk uji). */
export function mergeText(local: AppData, text: string): AppData {
  return mergeDataWithConflicts(local, parseBackup(text)).data;
}
