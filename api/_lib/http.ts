/** Helper respons JSON tanpa cache dan pemeriksaan permintaan. */

export const NO_STORE = "no-store";

export function jsonResponse(
  body: unknown,
  status = 200,
  headers: Record<string, string> = {},
): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": NO_STORE,
      ...headers,
    },
  });
}

export function errorResponse(
  status: number,
  error: string,
  message: string,
  headers: Record<string, string> = {},
): Response {
  return jsonResponse({ error, message }, status, headers);
}

/** Tolak metode selain POST. Mengembalikan null bila metode benar. */
export function rejectNonPost(request: Request): Response | null {
  if (request.method === "POST") return null;
  return errorResponse(405, "method_not_allowed", "Gunakan metode POST.", { Allow: "POST" });
}

/** Tolak permintaan POST dari asal lain (lapisan tambahan selain SameSite=Lax). */
export function rejectCrossOrigin(request: Request): Response | null {
  const origin = request.headers.get("origin");
  if (!origin) return null;
  try {
    if (new URL(origin).origin === new URL(request.url).origin) return null;
  } catch {
    // Origin tidak valid: tolak di bawah.
  }
  return errorResponse(403, "forbidden_origin", "Permintaan dari asal lain ditolak.");
}
