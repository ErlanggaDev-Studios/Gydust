import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import logoutHandler from "../auth/logout";
import refreshHandler from "../auth/refresh";
import tokenHandler from "../auth/token";
import { decryptRefreshToken, readCookie, SESSION_COOKIE } from "../_lib/session";

const SECRET_BYTES = Array.from({ length: 32 }, (_, index) => (index * 7 + 3) % 256);
const SECRET = btoa(String.fromCharCode(...SECRET_BYTES));
const BASE = "https://gydust.vercel.app";

let fetchMock: ReturnType<typeof vi.fn>;

function googleResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function cookieFrom(response: Response): string {
  const header = response.headers.get("set-cookie") ?? "";
  return header.split(";")[0];
}

function tokenRequest(body: unknown, headers: Record<string, string> = {}): Request {
  return new Request(`${BASE}/api/auth/token`, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...headers },
    body: JSON.stringify(body),
  });
}

function refreshRequest(cookie?: string, headers: Record<string, string> = {}): Request {
  const allHeaders: Record<string, string> = { ...headers };
  if (cookie) allHeaders.Cookie = cookie;
  return new Request(`${BASE}/api/auth/refresh`, { method: "POST", headers: allHeaders });
}

beforeEach(() => {
  vi.stubEnv("GYDUST_SESSION_SECRET", SECRET);
  vi.stubEnv("VITE_GOOGLE_CLIENT_ID", "web-client.apps.googleusercontent.com");
  vi.stubEnv("GOOGLE_CLIENT_SECRET", "client-secret-server");
  fetchMock = vi.fn();
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  vi.restoreAllMocks();
});

describe("POST /api/auth/token", () => {
  it("menukar kode dengan client secret server lalu menyimpan refresh token di cookie terenkripsi", async () => {
    fetchMock.mockResolvedValueOnce(
      googleResponse({ access_token: "akses-1", refresh_token: "refresh-1", expires_in: 3600 }),
    );
    const response = await tokenHandler.fetch(
      tokenRequest({
        code: "kode-1",
        redirectUri: `${BASE}/`,
        codeVerifier: "verifier-1",
      }),
    );
    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    const body = (await response.json()) as Record<string, unknown>;
    expect(body.accessToken).toBe("akses-1");
    expect(typeof body.expiresAt).toBe("number");
    expect(JSON.stringify(body)).not.toContain("refresh-1");
    expect(body).not.toHaveProperty("refreshToken");
    const setCookie = response.headers.get("set-cookie") ?? "";
    expect(setCookie).toContain(`${SESSION_COOKIE}=`);
    expect(setCookie).toContain("HttpOnly");
    expect(setCookie).toContain("Secure");
    expect(setCookie).toContain("SameSite=Lax");
    expect(setCookie).not.toContain("refresh-1");
    const encrypted = readCookie(
      new Request(`${BASE}/api/auth/refresh`, { headers: { Cookie: cookieFrom(response) } }),
    );
    expect(await decryptRefreshToken(encrypted, SECRET)).toBe("refresh-1");

    // Permintaan ke Google memakai client secret dari env server dan PKCE verifier.
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe("https://oauth2.googleapis.com/token");
    const sent = new URLSearchParams(String(init.body));
    expect(sent.get("grant_type")).toBe("authorization_code");
    expect(sent.get("code")).toBe("kode-1");
    expect(sent.get("redirect_uri")).toBe(`${BASE}/`);
    expect(sent.get("code_verifier")).toBe("verifier-1");
    expect(sent.get("client_id")).toBe("web-client.apps.googleusercontent.com");
    expect(sent.get("client_secret")).toBe("client-secret-server");
  });

  it("gagal jelas bila Google tidak mengirim refresh token", async () => {
    fetchMock.mockResolvedValueOnce(googleResponse({ access_token: "akses-1", expires_in: 3600 }));
    const response = await tokenHandler.fetch(
      tokenRequest({ code: "kode-1", redirectUri: `${BASE}/`, codeVerifier: "verifier-1" }),
    );
    expect(response.status).toBe(400);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(response.headers.get("set-cookie")).toBeNull();
    const body = (await response.json()) as { error: string; message: string };
    expect(body.error).toBe("no_refresh_token");
    expect(body.message).toMatch(/refresh token/i);
  });

  it("meneruskan penolakan Google tanpa membocorkan secret", async () => {
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    fetchMock.mockResolvedValueOnce(
      googleResponse({ error: "invalid_grant", error_description: "Bad Request" }, 400),
    );
    const response = await tokenHandler.fetch(
      tokenRequest({ code: "kode-1", redirectUri: `${BASE}/`, codeVerifier: "verifier-1" }),
    );
    expect(response.status).toBe(400);
    const text = await response.text();
    expect(text).toContain("Google menolak: invalid_grant (Bad Request)");
    expect(text).not.toContain("client-secret-server");
    expect(response.headers.get("set-cookie")).toBeNull();
    errorSpy.mockRestore();
  });

  it("menolak permintaan tanpa field wajib", async () => {
    const response = await tokenHandler.fetch(tokenRequest({ code: "kode-1" }));
    expect(response.status).toBe(400);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("mengembalikan 503 jelas bila env var server belum diisi", async () => {
    vi.stubEnv("GYDUST_SESSION_SECRET", "");
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    const response = await tokenHandler.fetch(
      tokenRequest({ code: "kode-1", redirectUri: `${BASE}/`, codeVerifier: "verifier-1" }),
    );
    expect(response.status).toBe(503);
    expect(response.headers.get("cache-control")).toBe("no-store");
    const body = (await response.json()) as { error: string; message: string };
    expect(body.error).toBe("server_not_configured");
    expect(body.message).toMatch(/belum dikonfigurasi/);
    expect(fetchMock).not.toHaveBeenCalled();
    errorSpy.mockRestore();
  });

  it("menolak secret yang bukan 32 byte base64", async () => {
    vi.stubEnv("GYDUST_SESSION_SECRET", btoa("pendek"));
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    const response = await tokenHandler.fetch(
      tokenRequest({ code: "kode-1", redirectUri: `${BASE}/`, codeVerifier: "verifier-1" }),
    );
    expect(response.status).toBe(503);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).not.toHaveBeenCalled();
    errorSpy.mockRestore();
  });

  it("menolak metode selain POST dan asal lain", async () => {
    const get = await tokenHandler.fetch(new Request(`${BASE}/api/auth/token`));
    expect(get.status).toBe(405);
    expect(get.headers.get("cache-control")).toBe("no-store");
    const cross = await tokenHandler.fetch(
      tokenRequest(
        { code: "kode-1", redirectUri: `${BASE}/`, codeVerifier: "verifier-1" },
        { Origin: "https://evil.example" },
      ),
    );
    expect(cross.status).toBe(403);
    expect(cross.headers.get("cache-control")).toBe("no-store");
    expect(fetchMock).not.toHaveBeenCalled();
  });
});

describe("POST /api/auth/refresh", () => {
  async function loginCookie(refreshToken = "refresh-1"): Promise<string> {
    fetchMock.mockResolvedValueOnce(
      googleResponse({ access_token: "akses-1", refresh_token: refreshToken, expires_in: 3600 }),
    );
    const response = await tokenHandler.fetch(
      tokenRequest({ code: "kode-1", redirectUri: `${BASE}/`, codeVerifier: "verifier-1" }),
    );
    return cookieFrom(response);
  }

  it("mengembalikan access token baru saja, tanpa refresh token", async () => {
    const cookie = await loginCookie("refresh-1");
    fetchMock.mockReset();
    fetchMock.mockResolvedValueOnce(googleResponse({ access_token: "akses-2", expires_in: 3600 }));
    const response = await refreshHandler.fetch(refreshRequest(cookie));
    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    const body = (await response.json()) as Record<string, unknown>;
    expect(body.accessToken).toBe("akses-2");
    expect(typeof body.expiresAt).toBe("number");
    expect(JSON.stringify(body)).not.toContain("refresh-1");
    expect(body).not.toHaveProperty("refreshToken");
    expect(response.headers.get("set-cookie")).toBeNull();
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe("https://oauth2.googleapis.com/token");
    const sent = new URLSearchParams(String(init.body));
    expect(sent.get("grant_type")).toBe("refresh_token");
    expect(sent.get("refresh_token")).toBe("refresh-1");
    expect(sent.get("client_id")).toBe("web-client.apps.googleusercontent.com");
    expect(sent.get("client_secret")).toBe("client-secret-server");
  });

  it("menyimpan refresh token baru di cookie bila Google memutarnya", async () => {
    const cookie = await loginCookie("refresh-1");
    fetchMock.mockReset();
    fetchMock.mockResolvedValueOnce(
      googleResponse({ access_token: "akses-2", refresh_token: "refresh-2", expires_in: 3600 }),
    );
    const response = await refreshHandler.fetch(refreshRequest(cookie));
    expect(response.status).toBe(200);
    const setCookie = response.headers.get("set-cookie") ?? "";
    expect(setCookie).toContain("HttpOnly");
    const encrypted = readCookie(
      new Request(`${BASE}/api/auth/refresh`, { headers: { Cookie: cookieFrom(response) } }),
    );
    expect(await decryptRefreshToken(encrypted, SECRET)).toBe("refresh-2");
    const body = await response.text();
    expect(body).not.toContain("refresh-2");
  });

  it("401 bila cookie tidak ada", async () => {
    const response = await refreshHandler.fetch(refreshRequest());
    expect(response.status).toBe(401);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(response.headers.get("set-cookie")).toContain("Max-Age=0");
    const body = (await response.json()) as { error: string };
    expect(body.error).toBe("session_expired");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("401 bila cookie rusak atau kunci berbeda", async () => {
    const response = await refreshHandler.fetch(refreshRequest(`${SESSION_COOKIE}=v1.rusak.sekali`));
    expect(response.status).toBe(401);
    expect(response.headers.get("set-cookie")).toContain("Max-Age=0");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("401 dan hapus cookie bila Google menolak refresh token (invalid_grant)", async () => {
    const cookie = await loginCookie("refresh-1");
    fetchMock.mockReset();
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    fetchMock.mockResolvedValueOnce(
      googleResponse({ error: "invalid_grant", error_description: "Token has been expired or revoked." }, 400),
    );
    const response = await refreshHandler.fetch(refreshRequest(cookie));
    expect(response.status).toBe(401);
    expect(response.headers.get("set-cookie")).toContain("Max-Age=0");
    expect(response.headers.get("cache-control")).toBe("no-store");
    const text = await response.text();
    expect(text).not.toContain("client-secret-server");
    errorSpy.mockRestore();
  });

  it("502 tanpa menghapus cookie bila Google sedang 5xx", async () => {
    const cookie = await loginCookie("refresh-1");
    fetchMock.mockReset();
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    fetchMock.mockResolvedValueOnce(googleResponse({}, 503));
    const response = await refreshHandler.fetch(refreshRequest(cookie));
    expect(response.status).toBe(502);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(response.headers.get("set-cookie")).toBeNull();
    errorSpy.mockRestore();
  });

  it("503 bila server belum dikonfigurasi tanpa menghapus cookie", async () => {
    const cookie = await loginCookie("refresh-1");
    fetchMock.mockReset();
    vi.stubEnv("GYDUST_SESSION_SECRET", "");
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    const response = await refreshHandler.fetch(refreshRequest(cookie));
    expect(response.status).toBe(503);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(response.headers.get("set-cookie")).toBeNull();
    expect(fetchMock).not.toHaveBeenCalled();
    errorSpy.mockRestore();
  });

  it("menolak asal lain", async () => {
    const response = await refreshHandler.fetch(
      refreshRequest(undefined, { Origin: "https://evil.example" }),
    );
    expect(response.status).toBe(403);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });
});

describe("POST /api/auth/logout", () => {
  it("menghapus cookie sesi dengan no-store", async () => {
    const response = await logoutHandler.fetch(
      new Request(`${BASE}/api/auth/logout`, { method: "POST", headers: { Origin: BASE } }),
    );
    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(response.headers.get("set-cookie")).toContain(`${SESSION_COOKIE}=;`);
    expect(response.headers.get("set-cookie")).toContain("Max-Age=0");
  });

  it("menolak metode lain", async () => {
    const response = await logoutHandler.fetch(new Request(`${BASE}/api/auth/logout`));
    expect(response.status).toBe(405);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });
});
