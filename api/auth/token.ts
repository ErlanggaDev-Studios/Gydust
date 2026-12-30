/**
 * POST /api/auth/token
 * Menukar authorization code + PKCE verifier ke Google memakai client secret server,
 * lalu menyimpan refresh token di cookie HttpOnly terenkripsi.
 */

import {
  googleClientIdFromEnv,
  googleClientSecretFromEnv,
  sessionSecretFromEnv,
} from "../_lib/env.js";
import {
  exchangeAuthorizationCode,
  GoogleRejectedError,
  GoogleUnavailableError,
  googleErrorMessage,
} from "../_lib/google.js";
import { errorResponse, jsonResponse, rejectCrossOrigin, rejectNonPost } from "../_lib/http.js";
import {
  importSessionKey,
  encryptRefreshToken,
  isHttpsRequest,
  SessionConfigError,
  sessionCookieHeader,
} from "../_lib/session.js";

interface TokenRequest {
  code?: unknown;
  redirectUri?: unknown;
  codeVerifier?: unknown;
}

export default {
  fetch(request: Request): Promise<Response> {
    return handleToken(request);
  },
};

async function handleToken(request: Request): Promise<Response> {
  const methodError = rejectNonPost(request);
  if (methodError) return methodError;
  const originError = rejectCrossOrigin(request);
  if (originError) return originError;

  const secret = sessionSecretFromEnv();
  const clientId = googleClientIdFromEnv();
  const clientSecret = googleClientSecretFromEnv();
  if (!secret || !clientId || !clientSecret) {
    console.error("Auth token belum dikonfigurasi", {
      hasSessionSecret: Boolean(secret),
      hasClientId: Boolean(clientId),
      hasClientSecret: Boolean(clientSecret),
    });
    return errorResponse(
      503,
      "server_not_configured",
      "Layanan sesi Google belum dikonfigurasi di server. Isi env var Vercel lalu deploy ulang.",
    );
  }
  try {
    await importSessionKey(secret);
  } catch (error) {
    if (error instanceof SessionConfigError) {
      console.error("GYDUST_SESSION_SECRET tidak valid:", error.message);
      return errorResponse(503, "server_not_configured", error.message);
    }
    throw error;
  }

  let payload: TokenRequest;
  try {
    payload = (await request.json()) as TokenRequest;
  } catch {
    return errorResponse(400, "invalid_request", "Isi permintaan bukan JSON yang valid.");
  }
  const code = typeof payload.code === "string" ? payload.code.trim() : "";
  const redirectUri = typeof payload.redirectUri === "string" ? payload.redirectUri.trim() : "";
  const codeVerifier = typeof payload.codeVerifier === "string" ? payload.codeVerifier.trim() : "";
  if (!code || !redirectUri || !codeVerifier) {
    return errorResponse(400, "invalid_request", "code, redirectUri, dan codeVerifier wajib diisi.");
  }
  try {
    const parsed = new URL(redirectUri);
    if (!/^https?:$/.test(parsed.protocol) || parsed.hash) throw new Error("bad redirect");
  } catch {
    return errorResponse(400, "invalid_request", "redirectUri tidak valid.");
  }

  try {
    const tokens = await exchangeAuthorizationCode({
      code,
      redirectUri,
      codeVerifier,
      clientId,
      clientSecret,
    });
    if (!tokens.refreshToken) {
      return errorResponse(
        400,
        "no_refresh_token",
        "Google tidak mengirim refresh token. Cabut akses Gydust di akun Google lalu coba masuk lagi.",
      );
    }
    const cookieValue = await encryptRefreshToken(tokens.refreshToken, secret);
    const expiresAt = Date.now() + tokens.expiresInSeconds * 1_000;
    return jsonResponse(
      { accessToken: tokens.accessToken, expiresAt },
      200,
      { "Set-Cookie": sessionCookieHeader(cookieValue, undefined, isHttpsRequest(request)) },
    );
  } catch (error) {
    if (error instanceof GoogleRejectedError) {
      console.error("Google menolak penukaran kode", {
        error: error.googleError,
        error_description: error.googleDescription,
      });
      return errorResponse(400, "google_rejected", googleErrorMessage(error.googleError, error.googleDescription));
    }
    if (error instanceof GoogleUnavailableError) {
      console.error("Google token endpoint gagal:", error.message);
      return errorResponse(502, "google_unavailable", error.message);
    }
    console.error("Tukar kode gagal saat menyimpan sesi:", error instanceof Error ? error.message : "unknown");
    return errorResponse(500, "server_error", "Sesi Google gagal disimpan di server. Coba lagi.");
  }
}
