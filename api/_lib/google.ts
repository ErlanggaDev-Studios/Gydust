/** Pertukaran dan pembaruan token Google di sisi server. Client secret tidak keluar dari sini. */

export const GOOGLE_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token";

export interface GoogleTokens {
  accessToken: string;
  /** Kosong bila Google tidak mengirim refresh token baru. */
  refreshToken: string;
  expiresInSeconds: number;
}

export class GoogleRejectedError extends Error {
  readonly status: number;
  readonly googleError: string;
  readonly googleDescription: string;

  constructor(status: number, googleError: string, googleDescription: string) {
    super(googleError || `http_${status}`);
    this.status = status;
    this.googleError = googleError;
    this.googleDescription = googleDescription;
  }
}

export class GoogleUnavailableError extends Error {}

async function postToken(fields: Record<string, string>): Promise<Record<string, unknown>> {
  let response: Response;
  try {
    response = await fetch(GOOGLE_TOKEN_ENDPOINT, {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams(fields).toString(),
      cache: "no-store",
    });
  } catch {
    throw new GoogleUnavailableError(
      "Tidak bisa menghubungi Google. Periksa koneksi internet lalu coba lagi.",
    );
  }
  const root = (await response.json().catch(() => ({}))) as Record<string, unknown>;
  if (!response.ok) {
    if (response.status >= 500) {
      throw new GoogleUnavailableError(`Google sedang bermasalah (${response.status}). Coba lagi nanti.`);
    }
    const error = typeof root.error === "string" ? root.error : `http_${response.status}`;
    const description = typeof root.error_description === "string" ? root.error_description : "";
    throw new GoogleRejectedError(response.status, error, description);
  }
  return root;
}

function parseTokens(root: Record<string, unknown>): GoogleTokens {
  const accessToken = typeof root.access_token === "string" ? root.access_token : "";
  if (!accessToken) {
    throw new GoogleUnavailableError("Google tidak mengirim access token.");
  }
  const refreshToken = typeof root.refresh_token === "string" ? root.refresh_token : "";
  const seconds = Math.min(86_400, Math.max(60, Number(root.expires_in) || 3_600));
  return { accessToken, refreshToken, expiresInSeconds: seconds };
}

export async function exchangeAuthorizationCode(input: {
  code: string;
  redirectUri: string;
  codeVerifier: string;
  clientId: string;
  clientSecret: string;
}): Promise<GoogleTokens> {
  const root = await postToken({
    grant_type: "authorization_code",
    code: input.code,
    client_id: input.clientId,
    client_secret: input.clientSecret,
    redirect_uri: input.redirectUri,
    code_verifier: input.codeVerifier,
  });
  return parseTokens(root);
}

export async function refreshGoogleAccessToken(input: {
  refreshToken: string;
  clientId: string;
  clientSecret: string;
}): Promise<GoogleTokens> {
  const root = await postToken({
    grant_type: "refresh_token",
    refresh_token: input.refreshToken,
    client_id: input.clientId,
    client_secret: input.clientSecret,
  });
  return parseTokens(root);
}

/** Pesan galat Google yang aman ditampilkan. Tidak pernah memuat token atau secret. */
export function googleErrorMessage(error: string, description?: string): string {
  if (error === "access_denied") return "Izin akun dibatalkan.";
  const detail = description?.trim();
  return detail ? `Google menolak: ${error} (${detail})` : `Google menolak: ${error}.`;
}
