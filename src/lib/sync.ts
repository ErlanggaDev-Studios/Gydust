/**
 * Sinkronisasi cadangan JSON ke tempat milik pengguna: WebDAV, GitHub,
 * Google Drive (appDataFolder), dan Dropbox. Aturan gabung sama dengan
 * Android (Merge.kt). Jaringan lokal (Wi-Fi) hanya tersedia di aplikasi
 * Android karena peramban tidak bisa membuka soket TCP/NSD.
 */

import type { AppData, SyncProviderKey, SyncSettings } from "./types";
import { exportJson } from "./backup";
import type { MergeReport } from "./backup";

export interface ProviderInfo {
  key: SyncProviderKey;
  label: string;
  description: string;
}

export const PROVIDERS: ProviderInfo[] = [
  { key: "off", label: "Nonaktif", description: "Pilih penyedia untuk mulai menyinkronkan." },
  { key: "webdav", label: "WebDAV", description: "Satu berkas di server Nextcloud, Synology, atau WebDAV lain." },
  { key: "drive", label: "Google Drive", description: "Folder aplikasi tersembunyi di Google Drive milikmu." },
  { key: "dropbox", label: "Dropbox", description: "Satu berkas /libratamentum.json di Dropbox milikmu." },
  { key: "github", label: "GitHub", description: "Commit diam-diam ke satu repo privat." },
  { key: "lan", label: "Jaringan lokal", description: "Ponsel dan perangkat lain di Wi-Fi yang sama, tanpa internet." },
];

export const SYNCHRONIZED_PROVIDERS: SyncProviderKey[] = ["webdav", "github", "drive", "dropbox"];

export function providerInfo(key: SyncProviderKey): ProviderInfo {
  return PROVIDERS.find((provider) => provider.key === key) ?? PROVIDERS[0];
}

export function providerLabel(key: SyncProviderKey): string {
  return providerInfo(key).label;
}

export const FILE_NAME = "libratamentum.json";
export const GITHUB_MESSAGE = "Libratamentum: sinkronkan pustaka";

export class SyncError extends Error {}

function ensureHttps(value: string, label: string): string {
  const target = value.trim();
  if (!/^https?:\/\//.test(target)) throw new SyncError(`${label} harus diawali https:// atau http://.`);
  return target;
}

function parentUrl(url: string): string {
  const clean = url.split("?")[0].replace(/\/+$/, "");
  const slash = clean.lastIndexOf("/");
  return slash <= "https://".length ? `${clean}/` : clean.slice(0, slash + 1);
}

function repoPath(value: string): string {
  const repo = value.trim().replace(/^\/+|\/+$/g, "");
  const parts = repo.split("/");
  if (parts.length !== 2 || parts.some((part) => part.trim() === "")) {
    throw new SyncError("Isi repo dengan bentuk pemilik/nama, misalnya namamu/libratamentum-cadangan.");
  }
  return repo;
}

function filePath(value: string): string {
  return value.trim().replace(/^\/+|\/+$/g, "") || FILE_NAME;
}

async function describeFailure(response: Response, action: string): Promise<never> {
  let detail = "";
  try {
    const text = await response.text();
    const root = JSON.parse(text) as Record<string, unknown>;
    const message = (root.error as { message?: string } | undefined)?.message ?? (root.message as string | undefined);
    if (message) detail = ` ${message}`;
  } catch {
    // Bukan JSON.
  }
  throw new SyncError(`${action} gagal (${response.status}).${detail}`);
}

function base64Utf8(text: string): string {
  const bytes = new TextEncoder().encode(text);
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary);
}

function decodeBase64Utf8(value: string): string {
  const binary = atob(value.replace(/\s/g, ""));
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  return new TextDecoder().decode(bytes);
}

/* ---------- Provider ---------- */

async function webdavDownload(sync: SyncSettings): Promise<string | null> {
  const url = ensureHttps(sync.webdavUrl, "Alamat WebDAV");
  const auth = `Basic ${btoa(`${sync.webdavUser}:${sync.webdavPassword}`)}`;
  let response: Response;
  try {
    response = await fetch(url, { method: "GET", headers: { Authorization: auth }, cache: "no-store" });
  } catch {
    throw new SyncError("Tidak bisa terhubung ke WebDAV. Periksa alamat dan izin CORS server.");
  }
  if (response.status === 404) return null;
  if (response.status === 401 || response.status === 403) {
    throw new SyncError("WebDAV menolak kata sandi. Periksa nama pengguna dan sandi aplikasi.");
  }
  if (!response.ok) await describeFailure(response, "Unduh dari WebDAV");
  return response.text();
}

async function webdavUpload(sync: SyncSettings, text: string): Promise<void> {
  const url = ensureHttps(sync.webdavUrl, "Alamat WebDAV");
  const auth = `Basic ${btoa(`${sync.webdavUser}:${sync.webdavPassword}`)}`;
  let response: Response;
  try {
    response = await fetch(url, {
      method: "PUT",
      headers: { Authorization: auth, "Content-Type": "application/json; charset=utf-8" },
      body: text,
    });
  } catch {
    throw new SyncError("Tidak bisa terhubung ke WebDAV. Periksa alamat dan izin CORS server.");
  }
  if (response.status === 404 || response.status === 409) {
    throw new SyncError(
      `Folder ${parentUrl(url)} belum ada di server. Buat foldernya dulu, lalu coba lagi.`,
    );
  }
  if (!response.ok) await describeFailure(response, "Unggah ke WebDAV");
}

async function githubHeaders(token: string): Promise<Record<string, string>> {
  if (!token.trim()) throw new SyncError("Isi token GitHub dulu.");
  return {
    Authorization: `Bearer ${token.trim()}`,
    Accept: "application/vnd.github+json",
    "X-GitHub-Api-Version": "2022-11-28",
  };
}

async function githubDownload(sync: SyncSettings): Promise<string | null> {
  const repo = repoPath(sync.githubRepo);
  const path = filePath(sync.githubPath);
  const branch = sync.githubBranch.trim() || "main";
  const headers = await githubHeaders(sync.githubToken);
  const api = `https://api.github.com/repos/${repo}/contents/${path}`;
  let response: Response;
  try {
    response = await fetch(`${api}?ref=${encodeURIComponent(branch)}`, { headers, cache: "no-store" });
  } catch {
    throw new SyncError("Tidak bisa terhubung ke GitHub. Periksa koneksi internet.");
  }
  if (response.status === 404) return null;
  if (response.status === 401) throw new SyncError("Token GitHub ditolak. Buat token baru.");
  if (!response.ok) await describeFailure(response, "Unduh dari GitHub");
  const root = (await response.json()) as unknown;
  if (Array.isArray(root)) {
    throw new SyncError("Path di repo menunjuk folder, bukan berkas. Isi dengan libratamentum.json.");
  }
  const object = root as Record<string, unknown>;
  const content = typeof object.content === "string" ? object.content : "";
  if (object.encoding !== "base64" || !content.trim()) {
    throw new SyncError("Berkas di GitHub terlalu besar untuk Contents API. Pakai berkas lain.");
  }
  return decodeBase64Utf8(content);
}

async function githubUpload(sync: SyncSettings, text: string): Promise<void> {
  const repo = repoPath(sync.githubRepo);
  const path = filePath(sync.githubPath);
  const branch = sync.githubBranch.trim() || "main";
  const headers = await githubHeaders(sync.githubToken);
  const api = `https://api.github.com/repos/${repo}/contents/${path}`;
  const current = await fetch(`${api}?ref=${encodeURIComponent(branch)}`, { headers, cache: "no-store" });
  let sha: string | null = null;
  if (current.status === 404) sha = null;
  else if (current.ok) {
    const object = (await current.json()) as Record<string, unknown>;
    sha = typeof object.sha === "string" ? object.sha : null;
  } else if (current.status === 401) throw new SyncError("Token GitHub ditolak. Buat token baru.");
  else await describeFailure(current, "Periksa berkas GitHub");
  const payload: Record<string, string> = {
    message: GITHUB_MESSAGE,
    content: base64Utf8(text),
    branch,
  };
  if (sha) payload.sha = sha;
  let response: Response;
  try {
    response = await fetch(api, {
      method: "PUT",
      headers: { ...headers, "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    });
  } catch {
    throw new SyncError("Tidak bisa terhubung ke GitHub. Periksa koneksi internet.");
  }
  if (!response.ok) await describeFailure(response, "Unggah ke GitHub");
}

/* ---------- OAuth (Google Drive & Dropbox) ---------- */

interface OAuthConfig {
  authEndpoint: string;
  tokenEndpoint: string;
  scope: string;
  extraAuth: Record<string, string>;
}

const OAUTH: Record<"drive" | "dropbox", OAuthConfig> = {
  drive: {
    authEndpoint: "https://accounts.google.com/o/oauth2/v2/auth",
    tokenEndpoint: "https://oauth2.googleapis.com/token",
    scope: "https://www.googleapis.com/auth/drive.appdata",
    extraAuth: { access_type: "offline", prompt: "consent" },
  },
  dropbox: {
    authEndpoint: "https://www.dropbox.com/oauth2/authorize",
    tokenEndpoint: "https://api.dropboxapi.com/oauth2/token",
    scope: "",
    extraAuth: { token_access_type: "offline" },
  },
};

export function oauthRedirectUri(): string {
  return `${window.location.origin}${window.location.pathname}`;
}

function randomToken(): string {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  return base64Url(bytes);
}

function base64Url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

async function codeChallenge(verifier: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier));
  return base64Url(new Uint8Array(digest));
}

const OAUTH_STORAGE = "libratamentum.oauth";

export async function startOAuth(provider: "drive" | "dropbox", sync: SyncSettings): Promise<void> {
  if (!sync.clientId.trim()) throw new SyncError("Isi Client ID / App key dulu.");
  const config = OAUTH[provider];
  const verifier = randomToken();
  const state = randomToken();
  sessionStorage.setItem(
    OAUTH_STORAGE,
    JSON.stringify({ provider, verifier, state, redirectUri: oauthRedirectUri() }),
  );
  const params = new URLSearchParams({
    client_id: sync.clientId.trim(),
    response_type: "code",
    redirect_uri: oauthRedirectUri(),
    code_challenge: await codeChallenge(verifier),
    code_challenge_method: "S256",
    state,
    ...config.extraAuth,
  });
  if (config.scope) params.set("scope", config.scope);
  window.location.href = `${config.authEndpoint}?${params.toString()}`;
}

function parseTokens(root: Record<string, unknown>) {
  const access = typeof root.access_token === "string" ? root.access_token : "";
  if (!access) throw new SyncError("Penyedia tidak mengirim token akses.");
  const refresh = typeof root.refresh_token === "string" ? root.refresh_token : "";
  const seconds = Math.min(86_400, Math.max(60, Number(root.expires_in) || 3_600));
  return { accessToken: access, refreshToken: refresh, expiresAt: Date.now() + seconds * 1_000 };
}

async function exchangeCode(
  provider: "drive" | "dropbox",
  code: string,
  verifier: string,
  redirectUri: string,
  sync: SyncSettings,
) {
  const config = OAUTH[provider];
  const fields = new URLSearchParams({
    grant_type: "authorization_code",
    code,
    client_id: sync.clientId.trim(),
    redirect_uri: redirectUri,
    code_verifier: verifier,
  });
  if (sync.clientSecret.trim()) fields.set("client_secret", sync.clientSecret.trim());
  const response = await fetch(config.tokenEndpoint, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: fields.toString(),
  });
  if (!response.ok) throw new SyncError(`Sambungan akun ditolak (${response.status}).`);
  return parseTokens((await response.json()) as Record<string, unknown>);
}

async function refreshTokens(
  provider: "drive" | "dropbox",
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Promise<string> {
  if (!sync.refreshToken) throw new SyncError("Akun belum tersambung. Tekan Sambungkan dulu.");
  const config = OAUTH[provider];
  const fields = new URLSearchParams({
    grant_type: "refresh_token",
    refresh_token: sync.refreshToken,
    client_id: sync.clientId.trim(),
  });
  if (sync.clientSecret.trim()) fields.set("client_secret", sync.clientSecret.trim());
  const response = await fetch(config.tokenEndpoint, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: fields.toString(),
  });
  if (!response.ok) {
    throw new SyncError(`Token akun tidak bisa diperbarui (${response.status}). Sambungkan ulang akun.`);
  }
  const tokens = parseTokens((await response.json()) as Record<string, unknown>);
  updateSync({
    accessToken: tokens.accessToken,
    refreshToken: tokens.refreshToken || sync.refreshToken,
    tokenExpiresAt: tokens.expiresAt,
  });
  return tokens.accessToken;
}

/** Selesaikan pengalihan OAuth di halaman ini. Mengembalikan nama penyedia atau null. */
export async function completeOAuth(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Promise<"drive" | "dropbox" | null> {
  const params = new URLSearchParams(window.location.search);
  const code = params.get("code");
  const state = params.get("state");
  if (!code || !state) return null;
  const raw = sessionStorage.getItem(OAUTH_STORAGE);
  const cleanUrl = () => {
    params.delete("code");
    params.delete("state");
    const rest = params.toString();
    window.history.replaceState(null, "", `${window.location.pathname}${rest ? `?${rest}` : ""}${window.location.hash}`);
  };
  if (!raw) {
    cleanUrl();
    throw new SyncError("Balasan peramban tidak cocok. Coba sambungkan lagi.");
  }
  const saved = JSON.parse(raw) as {
    provider: "drive" | "dropbox";
    verifier: string;
    state: string;
    redirectUri: string;
  };
  sessionStorage.removeItem(OAUTH_STORAGE);
  cleanUrl();
  if (saved.state !== state) throw new SyncError("Balasan peramban tidak cocok. Coba sambungkan lagi.");
  const tokens = await exchangeCode(saved.provider, code, saved.verifier, saved.redirectUri, sync);
  updateSync({
    accessToken: tokens.accessToken,
    refreshToken: tokens.refreshToken || sync.refreshToken,
    tokenExpiresAt: tokens.expiresAt,
    clientId: sync.clientId,
  });
  return saved.provider;
}

async function driveToken(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
  force: boolean,
): Promise<string> {
  if (!force && sync.accessToken && sync.tokenExpiresAt > Date.now() + 60_000) return sync.accessToken;
  return refreshTokens("drive", sync, updateSync);
}

async function driveRequest(
  provider: "drive" | "dropbox",
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
  run: (token: string) => Promise<Response>,
): Promise<Response> {
  let token = await (provider === "drive" ? driveToken(sync, updateSync, false) : dropboxToken(sync, updateSync, false));
  let response = await run(token);
  if (response.status === 401) {
    token = await (provider === "drive" ? driveToken(sync, updateSync, true) : dropboxToken(sync, updateSync, true));
    response = await run(token);
  }
  return response;
}

async function dropboxToken(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
  force: boolean,
): Promise<string> {
  if (!force && sync.accessToken && sync.tokenExpiresAt > Date.now() + 60_000) return sync.accessToken;
  return refreshTokens("dropbox", sync, updateSync);
}

const DRIVE_API = "https://www.googleapis.com/drive/v3/files";
const DRIVE_UPLOAD = "https://www.googleapis.com/upload/drive/v3/files";

async function driveIds(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Promise<string[]> {
  const query = encodeURIComponent(`name='${FILE_NAME}' and trashed=false`);
  const response = await driveRequest("drive", sync, updateSync, (token) =>
    fetch(
      `${DRIVE_API}?spaces=appDataFolder&q=${query}&fields=${encodeURIComponent("files(id,modifiedTime)")}&orderBy=${encodeURIComponent("modifiedTime desc")}&pageSize=20`,
      { headers: { Authorization: `Bearer ${token}` }, cache: "no-store" },
    ),
  );
  if (!response.ok) await describeFailure(response, "Cari berkas di Google Drive");
  const root = (await response.json()) as { files?: { id?: string }[] };
  return (root.files ?? []).map((file) => file.id).filter((id): id is string => Boolean(id));
}

async function driveDownload(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Promise<string | null> {
  const ids = await driveIds(sync, updateSync);
  if (ids.length === 0) return null;
  const response = await driveRequest("drive", sync, updateSync, (token) =>
    fetch(`${DRIVE_API}/${ids[0]}?alt=media`, {
      headers: { Authorization: `Bearer ${token}` },
      cache: "no-store",
    }),
  );
  if (response.status === 404) return null;
  if (!response.ok) await describeFailure(response, "Unduh dari Google Drive");
  return response.text();
}

async function driveUpload(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
  text: string,
): Promise<void> {
  const old = await driveIds(sync, updateSync);
  const boundary = `libratamentum${Date.now()}`;
  const metadata = JSON.stringify({ name: FILE_NAME, parents: ["appDataFolder"] });
  const body =
    `--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${metadata}\r\n` +
    `--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${text}\r\n` +
    `--${boundary}--\r\n`;
  const response = await driveRequest("drive", sync, updateSync, (token) =>
    fetch(`${DRIVE_UPLOAD}?uploadType=multipart&fields=id`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": `multipart/related; boundary=${boundary}`,
      },
      body,
    }),
  );
  if (!response.ok) await describeFailure(response, "Unggah ke Google Drive");
  for (const id of old) {
    try {
      await driveRequest("drive", sync, updateSync, (token) =>
        fetch(`${DRIVE_API}/${id}`, { method: "DELETE", headers: { Authorization: `Bearer ${token}` } }),
      );
    } catch {
      // Salinan lama dibersihkan pada unggahan berikutnya.
    }
  }
}

async function dropboxDownload(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Promise<string | null> {
  const response = await driveRequest("dropbox", sync, updateSync, (token) =>
    fetch("https://content.dropboxapi.com/2/files/download", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Dropbox-API-Arg": JSON.stringify({ path: `/${FILE_NAME}` }),
      },
    }),
  );
  if (response.status === 409) return null;
  if (!response.ok) await describeFailure(response, "Unduh dari Dropbox");
  return response.text();
}

async function dropboxUpload(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
  text: string,
): Promise<void> {
  const response = await driveRequest("dropbox", sync, updateSync, (token) =>
    fetch("https://content.dropboxapi.com/2/files/upload", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Dropbox-API-Arg": JSON.stringify({
          path: `/${FILE_NAME}`,
          mode: "overwrite",
          autorename: false,
          mute: true,
        }),
        "Content-Type": "application/octet-stream",
      },
      body: text,
    }),
  );
  if (!response.ok) await describeFailure(response, "Unggah ke Dropbox");
}

/* ---------- API publik ---------- */

export interface Remote {
  download: () => Promise<string | null>;
  upload: (text: string) => Promise<void>;
}

export function remoteFor(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Remote {
  switch (sync.provider) {
    case "webdav":
      return { download: () => webdavDownload(sync), upload: (text) => webdavUpload(sync, text) };
    case "github":
      return { download: () => githubDownload(sync), upload: (text) => githubUpload(sync, text) };
    case "drive":
      return {
        download: () => driveDownload(sync, updateSync),
        upload: (text) => driveUpload(sync, updateSync, text),
      };
    case "dropbox":
      return {
        download: () => dropboxDownload(sync, updateSync),
        upload: (text) => dropboxUpload(sync, updateSync, text),
      };
    default:
      throw new SyncError("Pilih penyedia sinkronisasi dulu.");
  }
}

export async function online(): Promise<boolean> {
  if (typeof navigator !== "undefined" && navigator.onLine === false) return false;
  return true;
}

export interface SyncStatus {
  kind: "message" | "error";
  text: string;
}

export async function testSync(
  sync: SyncSettings,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Promise<string> {
  try {
    const remote = remoteFor(sync, updateSync);
    const text = await remote.download();
    updateSync({ lastError: "" });
    return text === null ? "Terhubung. Berkas belum ada di sana." : "Terhubung. Berkas cadangan bisa dibaca.";
  } catch (error) {
    const message = error instanceof Error ? error.message : "Uji sinkronisasi gagal.";
    updateSync({ lastError: message });
    throw new SyncError(message);
  }
}

export async function pushSync(
  sync: SyncSettings,
  data: AppData,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Promise<string> {
  try {
    const remote = remoteFor(sync, updateSync);
    await remote.upload(exportJson(data));
    updateSync({ lastSyncAt: Date.now(), lastError: "" });
    return "Cadangan terunggah.";
  } catch (error) {
    const message = error instanceof Error ? error.message : "Unggah gagal.";
    updateSync({ lastError: message });
    throw new SyncError(message);
  }
}

export async function pullSync(
  sync: SyncSettings,
  applySync: (text: string) => MergeReport,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Promise<string> {
  try {
    const remote = remoteFor(sync, updateSync);
    const text = await remote.download();
    if (text === null) {
      updateSync({ lastSyncAt: Date.now(), lastError: "" });
      return "Belum ada cadangan di sana.";
    }
    const report = applySync(text);
    updateSync({ lastSyncAt: Date.now(), lastError: "" });
    return `Digabung. ${report.text}`;
  } catch (error) {
    const message = error instanceof Error ? error.message : "Unduh gagal.";
    updateSync({ lastError: message });
    throw new SyncError(message);
  }
}

/** Tarik, gabung, lalu unggah hasil gabungan (sinkronisasi dua arah). */
export async function syncNow(
  sync: SyncSettings,
  getData: () => AppData,
  applySync: (text: string) => MergeReport,
  updateSync: (patch: Partial<SyncSettings>) => void,
): Promise<string> {
  try {
    const remote = remoteFor(sync, updateSync);
    const text = await remote.download();
    let prefix = "Cadangan pertama diunggah.";
    if (text !== null) {
      const report = applySync(text);
      prefix = `Digabung. ${report.text}`;
    }
    await remote.upload(exportJson(getData()));
    updateSync({ lastSyncAt: Date.now(), lastError: "" });
    return prefix;
  } catch (error) {
    const message = error instanceof Error ? error.message : "Sinkronisasi gagal.";
    updateSync({ lastError: message });
    throw new SyncError(message);
  }
}
