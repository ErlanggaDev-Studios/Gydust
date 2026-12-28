/**
 * Pembacaan env var Vercel untuk fungsi sesi OAuth web.
 * Hanya berjalan di server; nilai tidak pernah dikirim ke peramban.
 */

export type ServerEnv = Record<string, string | undefined>;

export function serverEnv(): ServerEnv {
  const root = globalThis as unknown as { process?: { env?: ServerEnv } };
  return root.process?.env ?? {};
}

export function envValue(...names: string[]): string {
  const env = serverEnv();
  for (const name of names) {
    const value = env[name];
    if (typeof value === "string" && value.trim()) return value.trim();
  }
  return "";
}

/** Client ID publik OAuth web Google. */
export function googleClientIdFromEnv(): string {
  return envValue("GOOGLE_CLIENT_ID", "VITE_GOOGLE_CLIENT_ID");
}

/** Client secret OAuth web Google (hanya di server). */
export function googleClientSecretFromEnv(): string {
  return envValue("GOOGLE_CLIENT_SECRET", "GYDUST_GOOGLE_CLIENT_SECRET");
}

/** Kunci enkripsi cookie sesi: 32 byte acak dalam base64. */
export function sessionSecretFromEnv(): string {
  return envValue("GYDUST_SESSION_SECRET");
}
