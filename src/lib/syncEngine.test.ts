import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { exportJson, mergeDataWithConflicts, mergeReport, parseBackup } from "./backup";
import { SCHEMA_VERSION } from "./defaults";
import {
  GOOGLE_OAUTH_KEY,
  beginGoogleLogin,
  completeGoogleLogin,
  disconnectGoogle,
  engineState,
  googleErrorMessage,
  googleRedirectUri,
  isGoogleConnected,
  markLocalChange,
  pollOnce,
  resetEngineForTest,
  setGoogleTokenForTest,
  startEngine,
  subscribeEngine,
  syncInBackground,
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
        deletedAt: null,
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

describe("login Google (Authorization Code + PKCE lewat backend)", () => {
  function seedOAuth(state = "state-1", verifier = "verifier-1") {
    session.set(
      GOOGLE_OAUTH_KEY,
      JSON.stringify({ verifier, state, redirectUri: "https://gydust.vercel.app/" }),
    );
  }

  it("mengalihkan ke Google dengan PKCE tanpa client secret dan menyimpan verifier", async () => {
    const { location } = installBrowser();
    location.origin = "https://gydust.vercel.app";
    location.pathname = "/";
    location.hash = "#/sinkronisasi";
    await beginGoogleLogin();
    const target = new URL(location.href);
    expect(`${target.origin}${target.pathname}`).toBe("https://accounts.google.com/o/oauth2/v2/auth");
    expect(target.searchParams.get("client_id")).toBe("test-client.apps.googleusercontent.com");
    expect(target.searchParams.get("redirect_uri")).toBe("https://gydust.vercel.app/");
    expect(target.searchParams.get("response_type")).toBe("code");
    expect(target.searchParams.get("scope")).toBe("https://www.googleapis.com/auth/drive.appdata");
    expect(target.searchParams.get("access_type")).toBe("offline");
    expect(target.searchParams.get("prompt")).toBe("consent");
    expect(target.searchParams.get("code_challenge_method")).toBe("S256");
    expect(target.searchParams.get("code_challenge")).toBeTruthy();
    expect(target.searchParams.has("client_secret")).toBe(false);
    const saved = JSON.parse(session.get(GOOGLE_OAUTH_KEY) ?? "{}") as {
      verifier?: string;
      state?: string;
      redirectUri?: string;
    };
    expect(saved.state).toBe(target.searchParams.get("state"));
    expect((saved.verifier ?? "").length).toBeGreaterThanOrEqual(43);
    expect(saved.redirectUri).toBe("https://gydust.vercel.app/");
    expect(storage.size).toBe(0);
  });

  it("mengirim code + verifier ke /api/auth/token dan menyimpan access token di memori saja", async () => {
    const { location } = installBrowser("?code=kode-1&state=state-1&iss=google");
    location.origin = "https://gydust.vercel.app";
    location.pathname = "/";
    seedOAuth();
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      expect(String(input)).toBe("/api/auth/token");
      expect(init?.method).toBe("POST");
      expect(init?.credentials).toBe("same-origin");
      const body = JSON.parse(String(init?.body)) as Record<string, unknown>;
      expect(body).toEqual({
        code: "kode-1",
        redirectUri: "https://gydust.vercel.app/",
        codeVerifier: "verifier-1",
      });
      expect(body).not.toHaveProperty("client_secret");
      return json({ accessToken: "akses-baru", expiresAt: Date.now() + 3_600_000 });
    });
    expect(await completeGoogleLogin()).toBe(true);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(await isGoogleConnected()).toBe(true);
    expect(location.search).toBe("");
    expect(session.has(GOOGLE_OAUTH_KEY)).toBe(false);
    expect([...storage.values()].join("|")).not.toContain("akses-baru");
    expect(exportJson(appData([]))).not.toContain("akses-baru");
    expect(await completeGoogleLogin()).toBe(false);
  });

  it("menolak state yang tidak cocok tanpa memanggil backend", async () => {
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    installBrowser("?code=kode-1&state=salah");
    seedOAuth("benar");
    await expect(completeGoogleLogin()).rejects.toThrow("Balasan peramban tidak cocok");
    expect(fetchMock).not.toHaveBeenCalled();
    errorSpy.mockRestore();
  });

  it("menampilkan error dan error_description dari Google tanpa token", async () => {
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    const { location } = installBrowser("?error=access_denied&state=state-1");
    seedOAuth();
    await expect(completeGoogleLogin()).rejects.toThrow("Izin akun dibatalkan.");
    expect(errorSpy).toHaveBeenCalledWith("Google menolak permintaan login", {
      error: "access_denied",
      error_description: "",
    });
    expect(location.search).toBe("");
    expect(fetchMock).not.toHaveBeenCalled();
    expect(await isGoogleConnected()).toBe(false);
    errorSpy.mockRestore();
  });

  it("menampilkan pesan jelas saat backend belum dikonfigurasi (503)", async () => {
    installBrowser("?code=kode-1&state=state-1");
    seedOAuth();
    const message = "Layanan sesi Google belum dikonfigurasi di server. Isi env var Vercel lalu deploy ulang.";
    fetchMock.mockImplementation(async () =>
      json({ error: "server_not_configured", message }, 503),
    );
    await expect(completeGoogleLogin()).rejects.toThrow(message);
    expect(await isGoogleConnected()).toBe(false);
  });

  it("memulihkan sesi lewat /api/auth/refresh setelah tab dimuat ulang", async () => {
    installBrowser();
    fetchMock.mockImplementation(async () =>
      json({ accessToken: "dari-cookie", expiresAt: Date.now() + 3_600_000 }),
    );
    resetEngineForTest();
    expect(await isGoogleConnected()).toBe(true);
    expect(fetchMock).toHaveBeenCalledWith(
      "/api/auth/refresh",
      expect.objectContaining({ method: "POST", credentials: "same-origin" }),
    );
    expect(await isGoogleConnected()).toBe(true);
    // Panggilan kedua memakai access token di memori, bukan request baru.
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("access token kedaluwarsa diperbarui lewat /api/auth/refresh", async () => {
    installBrowser();
    setGoogleTokenForTest("lama", -5);
    fetchMock.mockImplementation(async () =>
      json({ accessToken: "segar", expiresAt: Date.now() + 3_600_000 }),
    );
    expect(await isGoogleConnected()).toBe(true);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(fetchMock).toHaveBeenCalledWith("/api/auth/refresh", expect.anything());
  });

  it("401 dari /api/auth/refresh menandai sesi habis", async () => {
    installBrowser();
    setGoogleTokenForTest("lama", -5);
    fetchMock.mockImplementation(async () =>
      json({ error: "session_expired", message: "Sesi Google habis, tekan Masuk ulang." }, 401),
    );
    startEngine(engineDeps(appData([chapter("sama", 10)])).deps);
    await vi.waitFor(() =>
      expect(engineState().message).toBe("Sesi Google habis, tekan Masuk ulang."),
    );
    expect(engineState().connected).toBe(false);
  });

  it("backend 5xx menampilkan pesan jelas dan bisa pulih pada percobaan berikutnya", async () => {
    installBrowser();
    setGoogleTokenForTest("lama", -5);
    const message = "Layanan sesi Google belum dikonfigurasi di server. Isi env var Vercel lalu deploy ulang.";
    fetchMock.mockImplementation(async (input: RequestInfo | URL) => {
      if (String(input) === "/api/auth/refresh") {
        return json({ error: "server_error", message }, 503);
      }
      throw new Error(`Tak terduga: ${String(input)}`);
    });
    startEngine(engineDeps(appData([chapter("sama", 10)])).deps);
    await vi.waitFor(() => expect(engineState().message).toBe(message));
    expect(engineState().lastError).toBe(message);
    // Backend pulih: sinkron berikutnya memakai token baru dan tidak berhenti permanen.
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url === "/api/auth/refresh") {
        return json({ accessToken: "segar", expiresAt: Date.now() + 3_600_000 });
      }
      if ((init?.method ?? "GET") === "GET" && url.includes("/drive/v2/files?")) {
        return json({ items: [] });
      }
      if (url.includes("/upload/drive/v2/files")) {
        return json({ id: "f1" });
      }
      throw new Error(`Tak terduga: ${url}`);
    });
    await syncNow();
    expect(engineState().connected).toBe(true);
    expect(engineState().lastError).toBe("");
    expect(engineState().message).toBe("Tersinkron.");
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

  it("putuskan akun memanggil /api/auth/logout dan menghapus token memori", async () => {
    installBrowser();
    setGoogleTokenForTest("akses");
    fetchMock.mockImplementation(async (input: RequestInfo | URL) => {
      if (String(input) === "/api/auth/logout") return json({ ok: true });
      if (String(input) === "/api/auth/refresh") {
        return json({ error: "session_expired", message: "Sesi Google habis, tekan Masuk ulang." }, 401);
      }
      throw new Error(`Tak terduga: ${String(input)}`);
    });
    await disconnectGoogle();
    expect(fetchMock).toHaveBeenCalledWith(
      "/api/auth/logout",
      expect.objectContaining({ method: "POST", credentials: "same-origin" }),
    );
    expect(await isGoogleConnected()).toBe(false);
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
      if (url === "/api/auth/refresh") {
        return json({ error: "session_expired", message: "Sesi Google habis, tekan Masuk ulang." }, 401);
      }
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
    expect(engineState().lastError).toBe("Sesi Google habis, tekan Masuk ulang.");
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

  it("buku lokal yang tertunda saat mesin belum aktif tetap terunggah setelah sesi pulih", async () => {
    installBrowser();
    setGoogleTokenForTest("a");
    const files = [{ id: "f1", etag: "e1", text: exportJson(appData([chapter("lama", 5)])) }];
    let uploads = 0;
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
        files[0] = { id: "f1", etag: "e2", text: String(init?.body) };
        return json({ id: "f1" });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    const base = appData([chapter("Tes", 10)]);
    const withBook = {
      ...base,
      books: [
        ...base.books,
        {
          id: "b-test",
          title: "Test 1",
          author: "",
          tags: [],
          cover: 0,
          coverImage: "",
          volumes: [],
          createdAt: 1,
          updatedAt: 1,
          deletedAt: null,
        },
      ],
    };
    const local = engineDeps(withBook);
    // Perubahan dibuat sebelum mesin aktif (misalnya tab baru dimuat sebelum sesi pulih).
    markLocalChange();
    expect(engineState().pending).toBe(true);
    startEngine(local.deps);
    await syncNow();
    expect(uploads).toBe(1);
    expect(files[0].text).toContain("Test 1");
    expect(engineState().pending).toBe(false);
  });

  it("data lokal yang berbeda dari cloud tetap didorong walau penanda antrean hilang", async () => {
    installBrowser();
    setGoogleTokenForTest("a");
    const files = [{ id: "f1", etag: "e1", text: exportJson(appData([chapter("lama", 5)])) }];
    let uploads = 0;
    storage.set("libratamentum.drive.etag", "e1");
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
        files[0] = { id: "f1", etag: "e2", text: String(init?.body) };
        return json({ id: "f1" });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    const base = appData([chapter("Tes", 10)]);
    const withBook = {
      ...base,
      books: [
        ...base.books,
        {
          id: "b-test",
          title: "Test 1",
          author: "",
          tags: [],
          cover: 0,
          coverImage: "",
          volumes: [],
          createdAt: 1,
          updatedAt: 1,
          deletedAt: null,
        },
      ],
    };
    const local = engineDeps(withBook);
    startEngine(local.deps);
    await syncNow();
    expect(uploads).toBe(1);
    expect(files[0].text).toContain("Test 1");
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

  it("tarik latar tanpa perubahan tetap memperbarui waktu sinkron tanpa status sibuk", async () => {
    installBrowser();
    vi.useFakeTimers();
    vi.setSystemTime(1_000_000);
    setGoogleTokenForTest("a");
    const text = exportJson(appData([chapter("sama", 10)]));
    storage.set("libratamentum.drive.etag", "e1");
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      if (method === "GET" && url.includes("/drive/v2/files?")) {
        return json({ items: [{ id: "f1", etag: "e1" }] });
      }
      if (method === "GET" && url.includes("alt=media")) {
        return new Response(text, { status: 200 });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    const local = engineDeps(appData([chapter("sama", 10)]));
    startEngine(local.deps);
    await vi.advanceTimersByTimeAsync(0);
    await syncNow();
    const settled = engineState();
    expect(settled.message).toBe("Tersinkron.");
    const seen: string[] = [];
    const unsubscribe = subscribeEngine(() => seen.push(engineState().message));
    await vi.advanceTimersByTimeAsync(25_000);
    unsubscribe();
    expect(seen).not.toContain("Menyinkronkan…");
    expect(engineState().message).toBe("Tersinkron.");
    expect(engineState().lastSyncAt).toBeGreaterThan(settled.lastSyncAt);
    expect(local.patches.at(-1)?.lastSyncAt).toBe(engineState().lastSyncAt);
    expect(engineState().busy).toBe(false);
  });

  it("tarik latar yang menemukan perubahan menampilkan proses lalu Tersinkron", async () => {
    installBrowser();
    setGoogleTokenForTest("a");
    const remoteText = exportJson(appData([chapter("dari cloud", 30), chapter2()]));
    storage.set("libratamentum.drive.etag", "e1");
    let uploads = 0;
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      if (method === "GET" && url.includes("/drive/v2/files?")) {
        return json({ items: [{ id: "f1", etag: "e2" }] });
      }
      if (method === "GET" && url.includes("alt=media")) {
        return new Response(remoteText, { status: 200 });
      }
      if (method === "PUT") {
        uploads += 1;
        return json({ id: "f1" });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    const local = engineDeps(appData([chapter("lokal", 10)]));
    startEngine(local.deps);
    await new Promise((resolve) => setTimeout(resolve, 0));
    const seen: string[] = [];
    const unsubscribe = subscribeEngine(() => seen.push(engineState().message));
    await syncInBackground();
    unsubscribe();
    expect(local.local.chapters.some((item) => item.body === "dari cloud")).toBe(true);
    expect(seen).toContain("Menyinkronkan…");
    expect(engineState().message).toBe("Tersinkron.");
    expect(engineState().busy).toBe(false);
    expect(engineState().lastSyncAt).toBeGreaterThan(0);
  });

  it("sinkron yang ditekan pengguna selalu menampilkan Menyinkronkan", async () => {
    installBrowser();
    setGoogleTokenForTest("a");
    const text = exportJson(appData([chapter("sama", 10)]));
    storage.set("libratamentum.drive.etag", "e1");
    const pending: { release: (() => void) | null } = { release: null };
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      if (method === "GET" && url.includes("/drive/v2/files?")) {
        await new Promise<void>((resolve) => {
          pending.release = resolve;
        });
        return json({ items: [{ id: "f1", etag: "e1" }] });
      }
      if (method === "GET" && url.includes("alt=media")) {
        return new Response(text, { status: 200 });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    startEngine(engineDeps(appData([chapter("sama", 10)])).deps);
    await new Promise((resolve) => setTimeout(resolve, 0));
    const run = syncNow();
    expect(engineState().busy).toBe(true);
    expect(engineState().message).toBe("Menyinkronkan…");
    await vi.waitFor(() => expect(pending.release).not.toBeNull());
    pending.release?.();
    await run;
    expect(engineState().busy).toBe(false);
    expect(engineState().message).toBe("Tersinkron.");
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

describe("antrean saat sinkron berjalan", () => {
  function scenario() {
    const browser = installBrowser();
    vi.useFakeTimers();
    setGoogleTokenForTest("a");
    const drive = {
      text: exportJson(appData([chapter("awal", 5)])),
      version: 0,
      holdUpload: null as null | Promise<void>,
      holdDownload: null as null | Promise<void>,
    };
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.includes("/drive/v2/files?")) return json({ items: [{ id: "f1", etag: `e${drive.version}` }] });
      if (url.includes("alt=media")) {
        const text = drive.text;
        const hold = drive.holdDownload;
        drive.holdDownload = null;
        if (hold) await hold;
        return new Response(text, { status: 200 });
      }
      if (init?.method === "PUT") {
        const body = String(init.body);
        if (drive.holdUpload) await drive.holdUpload;
        drive.text = body;
        drive.version += 1;
        return json({ id: "f1" });
      }
      throw new Error(`Tak terduga: ${url}`);
    });
    let data = appData([chapter("awal", 5)]);
    let base: AppData | null = null;
    const deps = {
      getData: () => data,
      applySync: (text: string) => {
        const remote = parseBackup(text);
        const merged = mergeDataWithConflicts(data, remote, Date.now(), base).data;
        const report = mergeReport(data, merged);
        base = remote;
        data = merged;
        return report;
      },
      updateSync: () => {},
    };
    return {
      drive,
      deps,
      body: () => data.chapters[0].body,
      edit: (body: string, at: number) => {
        data = appData([chapter(body, at)]);
        markLocalChange();
      },
      hide: () => {
        browser.documentStub.visibilityState = "hidden";
        browser.documentStub.dispatch("visibilitychange");
      },
    };
  }

  const gate = () => {
    let release!: () => void;
    const promise = new Promise<void>((resolve) => {
      release = resolve;
    });
    return { promise, release };
  };

  async function editDuringUpload() {
    const s = scenario();
    startEngine(s.deps);
    await vi.advanceTimersByTimeAsync(0);
    const upload = gate();
    s.drive.holdUpload = upload.promise;
    s.edit("edit-satu", 20);
    await vi.advanceTimersByTimeAsync(5_000);
    s.edit("edit-dua", 30);
    const finish = async () => {
      s.drive.holdUpload = null;
      upload.release();
      await vi.advanceTimersByTimeAsync(0);
    };
    return { s, finish };
  }

  it("tetap terkirim bila tab disembunyikan saat unggahan berjalan", async () => {
    const { s, finish } = await editDuringUpload();
    s.hide();
    await finish();
    expect(s.drive.text).toContain("edit-dua");
  });

  it("antrean tidak dihapus selama edit belum terkirim", async () => {
    const { s, finish } = await editDuringUpload();
    await finish();
    expect(s.drive.text).toContain("edit-dua");
    expect(engineState().pending).toBe(false);
  });

  it("edit tepat setelah unggahan tetap terkirim saat tab disembunyikan", async () => {
    const s = scenario();
    startEngine(s.deps);
    await vi.advanceTimersByTimeAsync(0);
    s.edit("edit-satu", 20);
    await vi.advanceTimersByTimeAsync(2_500);
    s.edit("edit-dua", 30);
    expect(engineState().pending).toBe(true);
    s.hide();
    await vi.advanceTimersByTimeAsync(5_000);
    expect(s.drive.text).toContain("edit-dua");
  });

  it("balasan polling yang basi tidak menimpa data yang lebih baru", async () => {
    const s = scenario();
    startEngine(s.deps);
    await vi.advanceTimersByTimeAsync(0);
    s.drive.text = exportJson(appData([chapter("versi-satu", 20)]));
    s.drive.version += 1;
    const download = gate();
    s.drive.holdDownload = download.promise;
    const polling = pollOnce();
    await vi.advanceTimersByTimeAsync(0);
    s.drive.text = exportJson(appData([chapter("versi-dua", 30)]));
    s.drive.version += 1;
    await syncNow();
    download.release();
    await polling;
    expect(s.body()).toBe("versi-dua");
  });
});

describe("polling melaporkan galat", () => {
  function pollingScenario() {
    installBrowser();
    setGoogleTokenForTest("a");
    const deps = engineDeps(appData([chapter("awal", 5)]));
    const remoteText = exportJson(appData([chapter("awal", 5)]));
    let failure: (() => Response | never) | null = null;
    fetchMock.mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      if (method === "GET" && url.includes("/drive/v2/files?")) {
        if (failure) return failure();
        return json({ items: [{ id: "f1", etag: "e1", modifiedDate: "2026-01-01T00:00:00Z" }] });
      }
      if (method === "GET" && url.includes("alt=media")) {
        return new Response(remoteText, { status: 200 });
      }
      throw new Error(`Tak terduga: ${method} ${url}`);
    });
    return {
      deps,
      setFailure: (next: (() => Response | never) | null) => {
        failure = next;
      },
    };
  }

  it("error jaringan saat polling dilaporkan dan polling berikutnya pulih", async () => {
    const s = pollingScenario();
    startEngine(s.deps.deps);
    await syncNow();
    s.deps.patches.length = 0;
    s.setFailure(() => {
      throw new TypeError("Failed to fetch");
    });
    await pollOnce();
    expect(engineState().lastError).toBe("Failed to fetch");
    expect(s.deps.patches.at(-1)?.lastError).toBe("Failed to fetch");
    s.setFailure(null);
    await pollOnce();
    expect(engineState().lastError).toBe("");
    expect(engineState().connected).toBe(true);
  });

  it("galat 5xx saat polling dilaporkan", async () => {
    const s = pollingScenario();
    startEngine(s.deps.deps);
    await syncNow();
    s.deps.patches.length = 0;
    s.setFailure(() => new Response("server error", { status: 503 }));
    await pollOnce();
    expect(engineState().lastError).toContain("gagal (503)");
    expect(s.deps.patches.at(-1)?.lastError).toContain("gagal (503)");
  });
});
