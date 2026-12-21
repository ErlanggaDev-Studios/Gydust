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
  disconnectGoogle,
  engineState,
  googleErrorMessage,
  googleRedirectUri,
  isGoogleConnected,
  markLocalChange,
  resetEngineForTest,
  setGoogleTokenForTest,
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

type TokenResponse = {
  access_token?: string;
  expires_in?: number;
  error?: string;
  error_description?: string;
};

function installGis(responder: (config: { client_id: string; scope: string }, respond: (res: TokenResponse) => void) => void) {
  let config:
    | {
        client_id: string;
        scope: string;
        callback: (res: TokenResponse) => void;
        error_callback?: (res: TokenResponse) => void;
      }
    | null = null;
  const requestAccessToken = vi.fn(() => {
    if (!config) throw new Error("initTokenClient belum dipanggil");
    const current = config;
    responder(current, (res) => current.callback(res));
  });
  const initTokenClient = vi.fn(
    (cfg: {
      client_id: string;
      scope: string;
      callback: (res: TokenResponse) => void;
      error_callback?: (res: TokenResponse) => void;
    }) => {
      config = cfg;
      return { requestAccessToken };
    },
  );
  (globalThis.window as unknown as { google?: unknown }).google = {
    accounts: { oauth2: { initTokenClient } },
  };
  return { initTokenClient, requestAccessToken, config: () => config };
}

describe("login Google (Identity Services token model)", () => {
  it("meminta token tanpa client secret dan tanpa pengalihan halaman", async () => {
    const { location } = installBrowser();
    const gis = installGis((_config, respond) => respond({ access_token: "akses", expires_in: 3600 }));
    await beginGoogleLogin();
    expect(gis.initTokenClient).toHaveBeenCalledTimes(1);
    const config = gis.config();
    expect(config?.client_id).toBe("test-client.apps.googleusercontent.com");
    expect(config?.scope).toBe("https://www.googleapis.com/auth/drive.appdata");
    expect(Object.keys(config ?? {})).not.toContain("client_secret");
    expect(gis.requestAccessToken).toHaveBeenCalledTimes(1);
    expect(gis.requestAccessToken).toHaveBeenCalledWith({ prompt: "consent" });
    expect(location.href).toBe("");
    expect(await isGoogleConnected()).toBe(true);
    // Token hanya di memori: tidak di IndexedDB dan tidak ikut ekspor JSON.
    expect(vault.has("google")).toBe(false);
    const exported = exportJson(appData([]));
    expect(exported).not.toContain("akses");
  });

  it("hanya meminta satu token walau login dipanggil ganda (StrictMode/render ulang)", async () => {
    installBrowser();
    let respondNow: ((res: TokenResponse) => void) | null = null;
    const gis = installGis((_config, respond) => {
      respondNow = respond;
    });
    const first = beginGoogleLogin();
    const second = beginGoogleLogin();
    await vi.waitFor(() => expect(respondNow).not.toBeNull());
    respondNow!({ access_token: "akses", expires_in: 3600 });
    await Promise.all([first, second]);
    expect(gis.initTokenClient).toHaveBeenCalledTimes(1);
    expect(gis.requestAccessToken).toHaveBeenCalledTimes(1);
  });

  it("menampilkan error dan error_description dari Google tanpa token", async () => {
    installBrowser();
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    installGis((_config, respond) =>
      respond({ error: "invalid_grant", error_description: "redirect_uri mismatch" }),
    );
    await expect(beginGoogleLogin()).rejects.toThrow(
      "Google menolak: invalid_grant (redirect_uri mismatch)",
    );
    expect(errorSpy).toHaveBeenCalledWith("Google menolak permintaan login", {
      error: "invalid_grant",
      error_description: "redirect_uri mismatch",
    });
    expect(await isGoogleConnected()).toBe(false);
    errorSpy.mockRestore();
  });

  it("memformat pesan galat Google", () => {
    expect(googleErrorMessage("invalid_grant", "redirect_uri mismatch")).toBe(
      "Google menolak: invalid_grant (redirect_uri mismatch)",
    );
    expect(googleErrorMessage("invalid_request")).toBe("Google menolak: invalid_request.");
    expect(googleErrorMessage("access_denied")).toBe("Izin akun dibatalkan.");
  });

  it("redirect URI persis origin + path tanpa hash dan query", () => {
    const { location } = installBrowser("?code=abc&iss=google");
    location.origin = "https://libratamentum.vercel.app";
    location.pathname = "/";
    location.hash = "#/sinkronisasi";
    expect(googleRedirectUri()).toBe("https://libratamentum.vercel.app/");
  });

  it("putuskan akun mencabut token lalu menghapus salinan lokal", async () => {
    installBrowser();
    setGoogleTokenForTest("akses");
    fetchMock.mockResolvedValue(new Response("", { status: 200 }));
    await disconnectGoogle();
    expect(await isGoogleConnected()).toBe(false);
    expect(vault.has("google")).toBe(false);
    const revoke = fetchMock.mock.calls.find((call) => String(call[0]).includes("/revoke"));
    expect(revoke).toBeTruthy();
    expect(String(revoke?.[0])).toContain("token=akses");
  });
});

describe("sinkronisasi Drive", () => {
  it("412 diulang: tarik, gabung, tulis ulang, maksimal 3 kali", async () => {
    installBrowser();
    setGoogleTokenForTest("a");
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
    setGoogleTokenForTest("a");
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

  it("401 menandai sesi habis dan meminta masuk ulang", async () => {
    installBrowser();
    setGoogleTokenForTest("lama");
    let listCalls = 0;
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      if (method === "GET" && url.includes("/drive/v2/files?")) {
        listCalls += 1;
        expect((init?.headers as Record<string, string>)?.Authorization).toBe("Bearer lama");
        return new Response("", { status: 401 });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    startEngine(engineDeps(appData([chapter("lokal", 20)])).deps);
    await syncNow();
    expect(listCalls).toBe(1);
    expect(engineState().lastError).toBe("Sesi Google habis. Tekan Masuk dengan Google.");
    expect(engineState().connected).toBe(false);
    expect(await isGoogleConnected()).toBe(false);
  });

  it("offline menyimpan antrean lalu mengunggah saat online", async () => {
    installBrowser();
    vi.useFakeTimers();
    vi.setSystemTime(1_000_000);
    setGoogleTokenForTest("a");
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
    setGoogleTokenForTest("a");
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
