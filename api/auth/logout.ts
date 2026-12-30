/** POST /api/auth/logout — menghapus cookie sesi. */

import { jsonResponse, rejectCrossOrigin, rejectNonPost } from "../_lib/http.js";
import { clearSessionCookieHeader, isHttpsRequest } from "../_lib/session.js";

export default {
  fetch(request: Request): Promise<Response> {
    return handleLogout(request);
  },
};

async function handleLogout(request: Request): Promise<Response> {
  const methodError = rejectNonPost(request);
  if (methodError) return methodError;
  const originError = rejectCrossOrigin(request);
  if (originError) return originError;
  return jsonResponse({ ok: true }, 200, {
    "Set-Cookie": clearSessionCookieHeader(isHttpsRequest(request)),
  });
}
