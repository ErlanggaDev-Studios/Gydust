import { afterEach, beforeEach, describe, expect, it } from "vitest";

import { STORAGE_KEY } from "./defaults";
import { cleanupLegacyDropboxStorage } from "./tokens";

const storage = new Map<string, string>();

beforeEach(() => {
  storage.clear();
  (globalThis as Record<string, unknown>).localStorage = {
    getItem: (key: string) => storage.get(key) ?? null,
    setItem: (key: string, value: string) => storage.set(key, String(value)),
    removeItem: (key: string) => storage.delete(key),
  };
});

afterEach(() => {
  delete (globalThis as Record<string, unknown>).localStorage;
});

function storedData(provider: string, withTokens = true) {
  return {
    schema: 3,
    books: [{ id: "b1", title: "Buku", author: "", tags: [], cover: 0, coverImage: "", volumes: [], createdAt: 1, updatedAt: 1, deletedAt: null }],
    chapters: [],
    snapshots: [],
    daily: [],
    tombstones: [],
    settings: {
      theme: "kertas",
      sync: {
        enabled: provider !== "off",
        provider,
        accessToken: withTokens ? "akses-dropbox" : "",
        refreshToken: withTokens ? "segar-dropbox" : "",
        tokenExpiresAt: withTokens ? 123 : 0,
        lastSyncAt: 99,
      },
    },
  };
}

describe("cleanupLegacyDropboxStorage", () => {
  it("menghapus token Dropbox lama saat penyedia bukan Dropbox tanpa menyentuh data lain", () => {
    storage.set(STORAGE_KEY, JSON.stringify(storedData("drive")));
    storage.set("libratamentum.drive.etag", "e1");
    storage.set("libratamentum.drive.pending", "1");
    storage.set("gydust_session", "cookie-google");
    expect(cleanupLegacyDropboxStorage()).toBe(true);
    const parsed = JSON.parse(storage.get(STORAGE_KEY) ?? "{}") as ReturnType<typeof storedData>;
    expect(parsed.books).toHaveLength(1);
    expect(parsed.settings.sync.provider).toBe("drive");
    expect(parsed.settings.sync.accessToken).toBe("");
    expect(parsed.settings.sync.refreshToken).toBe("");
    expect(parsed.settings.sync.tokenExpiresAt).toBe(0);
    expect(parsed.settings.sync.lastSyncAt).toBe(99);
    expect(storage.get("libratamentum.drive.etag")).toBe("e1");
    expect(storage.get("libratamentum.drive.pending")).toBe("1");
    expect(storage.get("gydust_session")).toBe("cookie-google");
  });

  it("mempertahankan token yang masih dipakai penyedia Dropbox", () => {
    storage.set(STORAGE_KEY, JSON.stringify(storedData("dropbox")));
    expect(cleanupLegacyDropboxStorage()).toBe(false);
    const parsed = JSON.parse(storage.get(STORAGE_KEY) ?? "{}") as ReturnType<typeof storedData>;
    expect(parsed.settings.sync.accessToken).toBe("akses-dropbox");
    expect(parsed.settings.sync.refreshToken).toBe("segar-dropbox");
    expect(parsed.settings.sync.tokenExpiresAt).toBe(123);
  });

  it("tidak mengubah penyimpanan yang tidak punya token atau rusak", () => {
    storage.set(STORAGE_KEY, JSON.stringify(storedData("webdav", false)));
    const before = storage.get(STORAGE_KEY);
    expect(cleanupLegacyDropboxStorage()).toBe(false);
    expect(storage.get(STORAGE_KEY)).toBe(before);
    storage.set(STORAGE_KEY, "{rusak");
    expect(cleanupLegacyDropboxStorage()).toBe(false);
    expect(storage.get(STORAGE_KEY)).toBe("{rusak");
  });
});
