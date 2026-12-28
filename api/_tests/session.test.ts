import { describe, expect, it } from "vitest";

import {
  clearSessionCookieHeader,
  decryptRefreshToken,
  encryptRefreshToken,
  importSessionKey,
  readCookie,
  SESSION_COOKIE,
  sessionCookieHeader,
  SessionConfigError,
  SessionCookieError,
} from "../_lib/session";

const SECRET_BYTES = Array.from({ length: 32 }, (_, index) => index + 1);
const SECRET = btoa(String.fromCharCode(...SECRET_BYTES));
const OTHER_SECRET = btoa(String.fromCharCode(...Array.from({ length: 32 }, (_, i) => 200 - i)));

describe("enkripsi cookie sesi", () => {
  it("bolak-balik refresh token dengan kunci 32 byte", async () => {
    const value = await encryptRefreshToken("refresh-rahasia-123", SECRET);
    expect(value.startsWith("v1.")).toBe(true);
    expect(value).not.toContain("refresh-rahasia-123");
    expect(await decryptRefreshToken(value, SECRET)).toBe("refresh-rahasia-123");
  });

  it("setiap enkripsi memakai IV baru", async () => {
    const first = await encryptRefreshToken("sama", SECRET);
    const second = await encryptRefreshToken("sama", SECRET);
    expect(first).not.toBe(second);
    expect(await decryptRefreshToken(first, SECRET)).toBe("sama");
    expect(await decryptRefreshToken(second, SECRET)).toBe("sama");
  });

  it("menolak cookie yang diubah atau kunci yang salah", async () => {
    const value = await encryptRefreshToken("refresh-rahasia-123", SECRET);
    const parts = value.split(".");
    const tampered = `${parts[0]}.${parts[1]}.${parts[2].slice(0, -2)}AA`;
    await expect(decryptRefreshToken(tampered, SECRET)).rejects.toBeInstanceOf(SessionCookieError);
    await expect(decryptRefreshToken(value, OTHER_SECRET)).rejects.toBeInstanceOf(SessionCookieError);
    await expect(decryptRefreshToken("bukan-cookie", SECRET)).rejects.toBeInstanceOf(SessionCookieError);
    await expect(decryptRefreshToken("", SECRET)).rejects.toBeInstanceOf(SessionCookieError);
  });

  it("menolak secret kosong, bukan base64, atau panjang salah", async () => {
    await expect(importSessionKey("")).rejects.toBeInstanceOf(SessionConfigError);
    await expect(importSessionKey("bukan base64!!!")).rejects.toBeInstanceOf(SessionConfigError);
    await expect(importSessionKey(btoa("terlalu-pendek"))).rejects.toBeInstanceOf(SessionConfigError);
  });

  it("header cookie HttpOnly, Secure, SameSite=Lax, dan penghapus cookie", () => {
    const header = sessionCookieHeader("v1.a.b");
    expect(header).toContain(`${SESSION_COOKIE}=v1.a.b`);
    expect(header).toContain("HttpOnly");
    expect(header).toContain("Secure");
    expect(header).toContain("SameSite=Lax");
    expect(header).toContain("Path=/");
    expect(header).toContain("Max-Age=2592000");
    const cleared = clearSessionCookieHeader();
    expect(cleared).toContain(`${SESSION_COOKIE}=;`);
    expect(cleared).toContain("Max-Age=0");
    expect(cleared).toContain("HttpOnly");
  });

  it("membaca cookie sesi dari header Cookie", () => {
    const request = new Request("https://gydust.vercel.app/api/auth/refresh", {
      headers: { Cookie: "lain=1; gydust_session=v1.abc.def; lagi=2" },
    });
    expect(readCookie(request)).toBe("v1.abc.def");
    const empty = new Request("https://gydust.vercel.app/api/auth/refresh");
    expect(readCookie(empty)).toBe("");
  });
});
