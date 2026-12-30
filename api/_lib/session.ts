/**
 * Cookie sesi HttpOnly berisi refresh token Google yang dienkripsi AES-256-GCM.
 * Kunci berasal dari env var `GYDUST_SESSION_SECRET` (32 byte acak, base64).
 */

export const SESSION_COOKIE = "gydust_session";
export const SESSION_MAX_AGE_SECONDS = 30 * 24 * 60 * 60;

const TOKEN_VERSION = "v1";
const AAD = new TextEncoder().encode("gydust-session-v1");

export class SessionConfigError extends Error {}

export class SessionCookieError extends Error {}

function decodeBase64(value: string): Uint8Array {
  const normalized = value.replace(/\s/g, "").replace(/-/g, "+").replace(/_/g, "/");
  const padded = normalized + "=".repeat((4 - (normalized.length % 4)) % 4);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

function encodeBase64Url(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i += 1) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

/** Validasi dan impor kunci AES-GCM dari `GYDUST_SESSION_SECRET`. */
export async function importSessionKey(secret: string): Promise<CryptoKey> {
  if (!secret) {
    throw new SessionConfigError("Env var GYDUST_SESSION_SECRET belum diisi di Vercel.");
  }
  let raw: Uint8Array;
  try {
    raw = decodeBase64(secret);
  } catch {
    throw new SessionConfigError("GYDUST_SESSION_SECRET bukan base64 yang valid.");
  }
  if (raw.length !== 32) {
    throw new SessionConfigError("GYDUST_SESSION_SECRET harus berisi 32 byte acak (base64).");
  }
  return crypto.subtle.importKey("raw", raw as BufferSource, { name: "AES-GCM" }, false, [
    "encrypt",
    "decrypt",
  ]);
}

/** Enkripsi refresh token menjadi nilai cookie berversi. */
export async function encryptRefreshToken(refreshToken: string, secret: string): Promise<string> {
  if (!refreshToken) throw new SessionCookieError("Refresh token kosong.");
  const key = await importSessionKey(secret);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const cipher = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv: iv as BufferSource, additionalData: AAD as BufferSource },
    key,
    new TextEncoder().encode(refreshToken),
  );
  return `${TOKEN_VERSION}.${encodeBase64Url(iv)}.${encodeBase64Url(new Uint8Array(cipher))}`;
}

/** Dekripsi nilai cookie sesi. Melempar SessionCookieError bila rusak atau kunci salah. */
export async function decryptRefreshToken(value: string, secret: string): Promise<string> {
  if (!value) throw new SessionCookieError("Cookie sesi kosong.");
  const parts = value.split(".");
  if (parts.length !== 3 || parts[0] !== TOKEN_VERSION) {
    throw new SessionCookieError("Cookie sesi tidak valid.");
  }
  let iv: Uint8Array;
  let cipher: Uint8Array;
  try {
    iv = decodeBase64(parts[1]);
    cipher = decodeBase64(parts[2]);
  } catch {
    throw new SessionCookieError("Cookie sesi tidak valid.");
  }
  if (iv.length !== 12 || cipher.length === 0) {
    throw new SessionCookieError("Cookie sesi tidak valid.");
  }
  try {
    const key = await importSessionKey(secret);
    const plain = await crypto.subtle.decrypt(
      { name: "AES-GCM", iv: iv as BufferSource, additionalData: AAD as BufferSource },
      key,
      cipher as BufferSource,
    );
    const refreshToken = new TextDecoder().decode(plain);
    if (!refreshToken) throw new SessionCookieError("Cookie sesi tidak valid.");
    return refreshToken;
  } catch (error) {
    if (error instanceof SessionConfigError || error instanceof SessionCookieError) throw error;
    throw new SessionCookieError("Cookie sesi tidak valid.");
  }
}

export function isHttpsRequest(request: Request): boolean {
  try {
    return new URL(request.url).protocol === "https:";
  } catch {
    return true;
  }
}

export function sessionCookieHeader(
  value: string,
  maxAge = SESSION_MAX_AGE_SECONDS,
  secure = true,
): string {
  const secureFlag = secure ? " Secure;" : "";
  return `${SESSION_COOKIE}=${value}; Path=/; HttpOnly;${secureFlag} SameSite=Lax; Max-Age=${maxAge}`;
}

export function clearSessionCookieHeader(secure = true): string {
  const secureFlag = secure ? " Secure;" : "";
  return `${SESSION_COOKIE}=; Path=/; HttpOnly;${secureFlag} SameSite=Lax; Max-Age=0`;
}

export function readCookie(request: Request, name = SESSION_COOKIE): string {
  const header = request.headers.get("cookie");
  if (!header) return "";
  for (const part of header.split(";")) {
    const index = part.indexOf("=");
    if (index < 0) continue;
    if (part.slice(0, index).trim() !== name) continue;
    const raw = part.slice(index + 1).trim();
    try {
      return decodeURIComponent(raw);
    } catch {
      return raw;
    }
  }
  return "";
}
