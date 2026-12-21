import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const { vault } = vi.hoisted(() => ({
  vault: new Map<string, { accessToken: string; refreshToken: string; expiresAt: number }>(),
}));

vi.mock("./tokens", () => ({
  readTokens: vi.fn(async (provider: string) => vault.get(provider) ?? null),
  saveTokens: vi.fn(async (provider: string, tokens: { accessToken: string; refreshToken: string; expiresAt: number }) => {
    vault.set(provider, tokens);
  }),
  clearTokens: vi.fn(async (provider: string) => {
    vault.delete(provider);
  }),
}));

import { exportJson, mergeDataWithConflicts, mergeReport, parseBackup } from "./backup";
import { SCHEMA_VERSION } from "./defaults";
import {
  beginGoogleLogin,
  completeGoogleLogin,
  disconnectGoogle,
  engineState,
  hasPendingGoogleLogin,
  markLocalChange,
  resetEngineForTest,
  startEngine,
  syncNow,
} from "./syncEngine";
import type { AppData, Chapter, SyncSettings } from "./types";

const storage = new Map<string, string>();
const session = new Map<string, string>();

function installBrowser(search = "") {
  const location = { origin: "https://app.example", pathname: "/", search, hash: "", href: "" };
  const listeners = new Map<string, Set<() => void>>();
  const docListeners = new Map<string, Set<() => void>>();
  const documentStub = {
    visibilityState: "visible" as "visible" | "hidden",
    addEventListener: (name: string, fn: () => void) => {
      const set = docListeners.get(name) ?? new Set();
      set.add(fn);
      docListeners.set(name, set);
    },
    removeEventListener: (name: string, fn: () => void) => docListeners.get(name)?.delete(fn),
    dispatch: (name: string) => docListeners.get(name)?.forEach((fn) => fn()),
  };
  const windowStub = {
    location,
    history: {
      replaceState: (_state: unknown, _title: string, url: string) => {
        const parsed = new URL(url, "https://app.example");
        location.pathname = parsed.pathname;
        location.search = parsed.search;
        location.hash = parsed.hash;
      },
    },
    addEventListener: (name: string, fn: () => void) => {
      const set = listeners.get(name) ?? new Set();
      set.add(fn);
      listeners.set(name, set);
    },
    removeEventListener: (name: string, fn: () => void) => listeners.get(name)?.delete(fn),
    dispatch: (name: string) => listeners.get(name)?.forEach((fn) => fn()),
  };
  (globalThis as Record<string, unknown>).window = windowStub;
  (globalThis as Record<string, unknown>).document = documentStub;
  (globalThis as Record<string, unknown>).localStorage = {
    getItem: (key: string) => storage.get(key) ?? null,
    setItem: (key: string, value: string) => storage.set(key, String(value)),
    removeItem: (key: string) => storage.delete(key),
  };
  (globalThis as Record<string, unknown>).sessionStorage = {
    getItem: (key: string) => session.get(key) ?? null,
    setItem: (key: string, value: string) => session.set(key, String(value)),
    removeItem: (key: string) => session.delete(key),
  };
  return { location, documentStub, windowStub };
}

function syncSettings(overrides: Partial<SyncSettings> = {}): SyncSettings {
  return {
    enabled: true,
    provider: "drive",
    uploadOnClose: true,
    mergeOnOpen: true,
    webdavUrl: "",
    webdavUser: "",
    webdavPassword: "",
    githubRepo: "",
    githubPath: "libratamentum.json",
    githubBranch: "main",
    githubToken: "",
    clientId: "",
    clientSecret: "",
    accessToken: "",
    refreshToken: "",
    tokenExpiresAt: 0,
    lastSyncAt: 0,
    lastError: "",
    portableUpdatedAt: 0,
    ...overrides,
  };
}

function chapter(body: string, updatedAt: number): Chapter {
  return {
    id: "c1",
    bookId: "b1",
    volumeId: null,
    title: "Bab c1",
    body,
    markdown: false,
    spans: [],
    order: 0,
    createdAt: 1,
    updatedAt,
    deletedAt: null,
  };
}

function appData(chapters: Chapter[]): AppData {
  return {
    schema: SCHEMA_VERSION,
    books: [
      {
        id: "b1",
        title: "Buku",
        author: "",
        tags: [],
        cover: 0,
        coverImage: "",
        volumes: [],
        createdAt: 1,
        updatedAt: 1,
      },
    ],
    chapters,
    snapshots: [],
    daily: [],
    tombstones: [],
    settings: {
      theme: "kertas",
      fontSize: 19,
      lineHeight: 1.75,
      font: "serif",
      dailyGoal: 500,
      widthDp: 720,
      paragraphSpacing: 0.6,
      rulings: false,
      phrases: ["a"],
      lastDocId: null,
      exportFont: "ask",
      seenExportFontTip: false,
      autoBackup: false,
      backupFolder: "",
      backupDocUri: "",
      lastBackupAt: 0,
      exportFolder: "",
      editorFontKey: "",
      profile: { penName: "", fullName: "", bio: "" },
      sync: syncSettings(),
    },
  };
}

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function engineDeps(initial: AppData) {
  let local = initial;
  const patches: Partial<SyncSettings>[] = [];
  return {
    get local() {
      return local;
    },
    patches,
    deps: {
      getData: () => local,
      applySync: (text: string) => {
        const { data } = mergeDataWithConflicts(local, parseBackup(text));
        const report = mergeReport(local, data);
        local = data;
        return report;
      },
      updateSync: (patch: Partial<SyncSettings>) => {
        patches.push(patch);
      },
    },
  };
}

let fetchMock: ReturnType<typeof vi.fn>;

beforeEach(() => {
  storage.clear();
  session.clear();
  vault.clear();
  resetEngineForTest();
  vi.stubEnv("VITE_GOOGLE_CLIENT_ID", "test-client.apps.googleusercontent.com");
  fetchMock = vi.fn();
  (globalThis as Record<string, unknown>).fetch = fetchMock;
});

afterEach(() => {
  resetEngineForTest();
  vi.useRealTimers();
  vi.unstubAllEnvs();
});

describe("OAuth Google", () => {
  it("membuat URL PKCE tanpa client secret", async () => {
    const { location } = installBrowser();
    await beginGoogleLogin();
    const url = new URL(location.href);
    expect(url.origin + url.pathname).toBe("https://accounts.google.com/o/oauth2/v2/auth");
    expect(url.searchParams.get("client_id")).toBe("test-client.apps.googleusercontent.com");
    expect(url.searchParams.get("code_challenge_method")).toBe("S256");
    expect(url.searchParams.get("code_challenge")).toBeTruthy();
    expect(url.searchParams.get("scope")).toBe("https://www.googleapis.com/auth/drive.appdata");
    expect(url.searchParams.get("state")).toBeTruthy();
    expect(url.searchParams.has("client_secret")).toBe(false);
    expect(url.searchParams.get("access_type")).toBe("offline");
  });

  it("menolak state OAuth yang tidak cocok", async () => {
    installBrowser("?code=abc&state=salah");
    session.set("libratamentum.oauth.google", JSON.stringify({ verifier: "v", state: "benar", redirectUri: "https://app.example/" }));
    expect(hasPendingGoogleLogin()).toBe(true);
    await expect(completeGoogleLogin()).rejects.toThrow(/tidak cocok/);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("melaporkan izin yang dibatalkan dan membersihkan query", async () => {
    const { location } = installBrowser("?error=access_denied&state=benar");
    session.set("libratamentum.oauth.google", JSON.stringify({ verifier: "v", state: "benar", redirectUri: "https://app.example/" }));
    expect(hasPendingGoogleLogin()).toBe(true);
    await expect(completeGoogleLogin()).rejects.toThrow(/dibatalkan/);
    expect(location.search).toBe("");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("menyimpan token ke penyimpanan token, bukan ke data aplikasi", async () => {
    const { location } = installBrowser("?code=abc&state=benar");
    session.set("libratamentum.oauth.google", JSON.stringify({ verifier: "v", state: "benar", redirectUri: "https://app.example/" }));
    fetchMock.mockResolvedValueOnce(
      json({ access_token: "akses", refresh_token: "segar", expires_in: 3600 }),
    );
    await expect(completeGoogleLogin()).resolves.toBe(true);
    expect(vault.get("google")?.refreshToken).toBe("segar");
    expect(location.search).toBe("");
    const exported = exportJson(appData([]));
    expect(exported).not.toContain("segar");
    expect(exported).not.toContain("akses");
  });

  it("putuskan akun mencabut token lalu menghapus salinan lokal", async () => {
    installBrowser();
    vault.set("google", { accessToken: "akses", refreshToken: "segar", expiresAt: Date.now() + 3600_000 });
    fetchMock.mockResolvedValue(new Response("", { status: 200 }));
    await disconnectGoogle();
    expect(vault.has("google")).toBe(false);
    const revoke = fetchMock.mock.calls.find((call) => String(call[0]).includes("/revoke"));
    expect(revoke).toBeTruthy();
    expect(String(revoke?.[0])).toContain("token=segar");
  });
});

describe("sinkronisasi Drive", () => {
  it("412 diulang: tarik, gabung, tulis ulang, maksimal 3 kali", async () => {
    installBrowser();
    vault.set("google", { accessToken: "a", refreshToken: "r", expiresAt: Date.now() + 3600_000 });
    const files = [{ id: "f1", etag: "e1", text: exportJson(appData([chapter("jauh", 10)])) }];
    let uploads = 0;
    let firstRound = true;
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      if (method === "GET" && url.includes("/drive/v2/files?")) {
        return json({ items: files.map((file) => ({ id: file.id, etag: file.etag })) });
      }
      if (method === "GET" && url.includes("alt=media")) {
        return new Response(files[0].text, { status: 200 });
      }
      if (method === "PUT" && url.includes("/upload/drive/v2/files/")) {
        uploads += 1;
        expect(init?.headers).toMatchObject({ "If-Match": files[0].etag });
        if (firstRound) {
          firstRound = false;
          files[0] = { id: "f1", etag: "e2", text: exportJson(appData([chapter("jauh", 40), chapter2()])) };
          return new Response("", { status: 412 });
        }
        files[0] = { id: "f1", etag: "e3", text: String(init?.body) };
        return json({ id: "f1" });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    const local = engineDeps(appData([chapter("lokal", 20)]));
    startEngine(local.deps);
    await syncNow();
    expect(uploads).toBe(2);
    expect(local.local.chapters.map((item) => item.id).sort()).toEqual(["c1", "c2"]);
    expect(local.local.chapters.find((item) => item.id === "c1")?.body).toBe("jauh");
    expect(files[0].text).toContain('"c2"');
  });

  it("sering 412 gagal setelah 3 percobaan", async () => {
    installBrowser();
    vault.set("google", { accessToken: "a", refreshToken: "r", expiresAt: Date.now() + 3600_000 });
    let uploads = 0;
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      if (method === "GET" && url.includes("/drive/v2/files?")) {
        return json({ items: [{ id: "f1", etag: "e1" }] });
      }
      if (method === "GET" && url.includes("alt=media")) {
        return new Response(exportJson(appData([chapter("jauh", 5)])), { status: 200 });
      }
      if (method === "PUT" && url.includes("/upload/drive/v2/files/")) {
        uploads += 1;
        return new Response("", { status: 412 });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    startEngine(engineDeps(appData([chapter("lokal", 20)])).deps);
    await syncNow();
    expect(uploads).toBe(3);
    expect(engineState().lastError).toMatch(/sering berubah/);
  });

  it("401 memicu refresh token lalu mengulang permintaan", async () => {
    installBrowser();
    vault.set("google", { accessToken: "lama", refreshToken: "segar", expiresAt: Date.now() + 3600_000 });
    let listCalls = 0;
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      if (url.includes("oauth2.googleapis.com/token")) {
        return json({ access_token: "baru", expires_in: 3600 });
      }
      if (method === "GET" && url.includes("/drive/v2/files?")) {
        listCalls += 1;
        const auth = (init?.headers as Record<string, string>)?.Authorization;
        if (auth === "Bearer lama") return new Response("", { status: 401 });
        expect(auth).toBe("Bearer baru");
        return json({ items: [{ id: "f1", etag: "e1" }] });
      }
      if (method === "GET" && url.includes("alt=media")) {
        return new Response(exportJson(appData([chapter("jauh", 5)])), { status: 200 });
      }
      if (method === "PUT" && url.includes("/upload/drive/v2/files/")) {
        return json({ id: "f1" });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    startEngine(engineDeps(appData([chapter("lokal", 20)])).deps);
    await syncNow();
    expect(vault.get("google")?.accessToken).toBe("baru");
    expect(listCalls).toBeGreaterThanOrEqual(1);
    expect(engineState().lastError).toBe("");
  });

  it("offline menyimpan antrean lalu mengunggah saat online", async () => {
    installBrowser();
    vi.useFakeTimers();
    vi.setSystemTime(1_000_000);
    vault.set("google", { accessToken: "a", refreshToken: "r", expiresAt: Date.now() + 3600_000 });
    const files = [{ id: "f1", etag: "e1", text: exportJson(appData([chapter("jauh", 5)])) }];
    let online = false;
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      if (!online) throw new TypeError("Failed to fetch");
      const url = String(input);
      const method = init?.method ?? "GET";
      if (method === "GET" && url.includes("/drive/v2/files?")) {
        return json({ items: files.map((file) => ({ id: file.id, etag: file.etag })) });
      }
      if (method === "GET" && url.includes("alt=media")) {
        return new Response(files[0].text, { status: 200 });
      }
      if (method === "PUT" && url.includes("/upload/drive/v2/files/")) {
        files[0] = { id: "f1", etag: "e2", text: String(init?.body) };
        return json({ id: "f1" });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    const local = engineDeps(appData([chapter("lokal", 20)]));
    startEngine(local.deps);
    markLocalChange();
    expect(engineState().pending).toBe(true);
    await vi.advanceTimersByTimeAsync(2_000);
    expect(engineState().lastError).not.toBe("");
    expect(engineState().pending).toBe(true);
    online = true;
    await syncNow();
    expect(engineState().pending).toBe(false);
    expect(engineState().lastError).toBe("");
    expect(files[0].text).toContain("lokal");
  });

  it("polling berhenti saat tab tersembunyi", async () => {
    const { documentStub } = installBrowser();
    vi.useFakeTimers();
    vault.set("google", { accessToken: "a", refreshToken: "r", expiresAt: Date.now() + 3600_000 });
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if ((init?.method ?? "GET") === "GET" && url.includes("/drive/v2/files?")) {
        return json({ items: [] });
      }
      throw new Error(`Tak terduga: ${url}`);
    });
    documentStub.visibilityState = "hidden";
    startEngine(engineDeps(appData([chapter("lokal", 20)])).deps);
    await vi.advanceTimersByTimeAsync(30_000);
    expect(fetchMock).not.toHaveBeenCalled();
    documentStub.visibilityState = "visible";
    documentStub.dispatch("visibilitychange");
    await vi.advanceTimersByTimeAsync(0);
    expect(fetchMock).toHaveBeenCalled();
  });
});

function chapter2(): Chapter {
  return {
    id: "c2",
    bookId: "b1",
    volumeId: null,
    title: "Bab c2",
    body: "dari perangkat lain",
    markdown: false,
    spans: [],
    order: 1,
    createdAt: 1,
    updatedAt: 30,
    deletedAt: null,
  };
}
