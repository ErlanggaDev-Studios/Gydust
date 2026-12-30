/**
 * POST /api/auth/refresh
 * Membaca cookie sesi, meminta access token baru ke Google, dan mengembalikan
 * access token saja. Refresh token tidak pernah dikirim balik ke peramban.
 */

import {
  googleClientIdFromEnv,
  googleClientSecretFromEnv,
  sessionSecretFromEnv,
} from "../_lib/env.js";
import { GoogleRejectedError, GoogleUnavailableError, refreshGoogleAccessToken } from "../_lib/google.js";
import { errorResponse, jsonResponse, rejectCrossOrigin, rejectNonPost } from "../_lib/http.js";
import {
  clearSessionCookieHeader,
  decryptRefreshToken,
  encryptRefreshToken,
  importSessionKey,
  isHttpsRequest,
  readCookie,
  SessionConfigError,
  SessionCookieError,
  sessionCookieHeader,
} from "../_lib/session.js";

function expired(request: Request): Response {
  return errorResponse(
    401,
    "session_expired",
    "Sesi Google habis, tekan Masuk ulang.",
    { "Set-Cookie": clearSessionCookieHeader(isHttpsRequest(request)) },
  );
}

export default {
  fetch(request: Request): Promise<Response> {
    return handleRefresh(request);
  },
};

async function handleRefresh(request: Request): Promise<Response> {
  const methodError = rejectNonPost(request);
  if (methodError) return methodError;
  const originError = rejectCrossOrigin(request);
  if (originError) return originError;

  const secret = sessionSecretFromEnv();
  const clientId = googleClientIdFromEnv();
  const clientSecret = googleClientSecretFromEnv();
  if (!secret || !clientId || !clientSecret) {
    console.error("Auth refresh belum dikonfigurasi", {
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

  const cookieValue = readCookie(request);
  if (!cookieValue) return expired(request);

  let refreshToken: string;
  try {
    refreshToken = await decryptRefreshToken(cookieValue, secret);
  } catch (error) {
    if (error instanceof SessionCookieError) return expired(request);
    throw error;
  }

  try {
    const tokens = await refreshGoogleAccessToken({ refreshToken, clientId, clientSecret });
    const expiresAt = Date.now() + tokens.expiresInSeconds * 1_000;
    const headers: Record<string, string> = {};
    if (tokens.refreshToken) {
      // Google memutar refresh token: simpan penggantinya di cookie.
      headers["Set-Cookie"] = sessionCookieHeader(
        await encryptRefreshToken(tokens.refreshToken, secret),
        undefined,
        isHttpsRequest(request),
      );
    }
    return jsonResponse({ accessToken: tokens.accessToken, expiresAt }, 200, headers);
  } catch (error) {
    if (error instanceof GoogleRejectedError) {
      console.error("Google menolak refresh token", {
        error: error.googleError,
        error_description: error.googleDescription,
      });
      if (error.status === 400 && error.googleError === "invalid_grant") {
        return expired(request);
      }
      return errorResponse(502, "google_rejected", "Google menolak sesi. Coba masuk ulang.");
    }
    if (error instanceof GoogleUnavailableError) {
      console.error("Google refresh gagal:", error.message);
      return errorResponse(502, "google_unavailable", error.message);
    }
    console.error("Refresh sesi gagal:", error instanceof Error ? error.message : "unknown");
    return errorResponse(500, "server_error", "Sesi Google gagal diperbarui. Coba lagi.");
  }
}
