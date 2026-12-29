import { useEffect, useLayoutEffect, useRef } from "react";
import { Toasts } from "./components/Toasts";
import { Shell } from "./components/Shell";
import { exportJson } from "./lib/backup";
import { hasFolderPermission, writeToFolder } from "./lib/folders";
import { useDisplayMode, useScrollReveal } from "./lib/motion";
import { libraryAliasTarget, navigate, useRoute } from "./lib/router";
import { useStore } from "./lib/store";
import {
  SYNCHRONIZED_PROVIDERS,
  completeOAuth,
  online,
  pullSync,
  pushSync,
} from "./lib/sync";
import { GOOGLE_OAUTH_KEY, completeGoogleLogin, markLocalChange, startEngine } from "./lib/syncEngine";
import { toast } from "./lib/toast";
import { BookView } from "./screens/BookView";
import { EditorScreen } from "./screens/Editor";
import { FontPacksScreen } from "./screens/FontPacks";
import { HistoryScreen } from "./screens/History";
import { LibraryScreen } from "./screens/Library";
import { NotFoundScreen } from "./screens/NotFound";
import { SearchScreen } from "./screens/Search";
import { SettingsScreen } from "./screens/Settings";
import { StatsScreen } from "./screens/Stats";
import { SyncScreen } from "./screens/Sync";
import { TrashScreen } from "./screens/Trash";

const TITLES: Record<string, string> = {
  library: "Pustaka",
  book: "Buku",
  editor: "Menulis",
  history: "Riwayat",
  search: "Cari & ganti",
  stats: "Statistik",
  trash: "Sampah",
  settings: "Setelan",
  sync: "Sinkronisasi",
  fontpacks: "Paket font",
  notfound: "Tidak ditemukan",
};

const BACKUP_DEBOUNCE = 30_000;

function backupKey(data: ReturnType<ReturnType<typeof useStore>["getData"]>): string {
  return exportJson({
    ...data,
    settings: { ...data.settings, lastBackupAt: 0, backupDocUri: "" },
  });
}

function syncContentSignature(data: ReturnType<ReturnType<typeof useStore>["getData"]>): string {
  return JSON.stringify({
    books: data.books,
    chapters: data.chapters,
    snapshots: data.snapshots,
    daily: data.daily,
    tombstones: data.tombstones ?? [],
    profile: data.settings.profile,
    phrases: data.settings.phrases,
    dailyGoal: data.settings.dailyGoal,
    exportFont: data.settings.exportFont,
    portableUpdatedAt: data.settings.sync.portableUpdatedAt,
  });
}

export default function App() {
  const route = useRoute();
  const store = useStore();
  const { data, getData, updateSync, applySync, isFromSync, saveSyncBase, updateSettings } = store;
  const settings = data.settings;
  useDisplayMode();
  useScrollReveal(route.name);

  const oauthHandled = useRef(false);
  const syncStarted = useRef(false);
  const lastBackupRef = useRef("");
  const backupPausedRef = useRef(false);
  const hiddenUploadRef = useRef(false);
  const stopEngine = useRef<(() => void) | null>(null);
  const syncSignatureRef = useRef("");

  // Tema, warna bilah peramban, dan judul halaman.
  useEffect(() => {
    const root = document.documentElement;
    root.dataset.theme = settings.theme;
    const dark = settings.theme === "malam" || settings.theme === "grafit";
    document
      .querySelector('meta[name="theme-color"]')
      ?.setAttribute("content", dark ? "#121616" : settings.theme === "sepia" ? "#EBDFC9" : "#F4EFE4");
  }, [settings.theme]);

  useLayoutEffect(() => {
    window.scrollTo({ top: 0, behavior: "auto" });
  }, [route]);

  // Alias lama `#/pustaka` dan `#/beranda` diganti ke alamat kanonik `#/`.
  useEffect(() => {
    const target = libraryAliasTarget();
    if (target) window.history.replaceState(window.history.state, "", target);
  }, [route]);

  useEffect(() => {
    const activeChapterId = route.name === "editor" || route.name === "history" ? route.id : null;
    const chapter = activeChapterId ? data.chapters.find((item) => item.id === activeChapterId) : null;
    const page =
      route.name === "book"
        ? data.books.find((book) => book.id === route.id && book.deletedAt === null)?.title ?? TITLES[route.name]
        : chapter
          ? chapter.title
          : TITLES[route.name] ?? "Gydust";
    document.title = page === "Pustaka" ? "Gydust — menulis tanpa kehilangan" : `${page} — Gydust`;
  }, [route, data.books, data.chapters]);

  // Selesaikan pengalihan OAuth Dropbox (penyedia lama) dan login Google Drive
  // (Authorization Code + PKCE lewat backend sesi).
  useEffect(() => {
    if (oauthHandled.current) return;
    oauthHandled.current = true;
    let hasGoogle: boolean;
    try {
      hasGoogle = sessionStorage.getItem(GOOGLE_OAUTH_KEY) !== null;
    } catch {
      hasGoogle = false;
    }
    if (hasGoogle) {
      completeGoogleLogin()
        .then((connected) => {
          if (!connected) return;
          updateSync({ enabled: true, provider: "drive", lastError: "" });
          toast("Akun Google tersambung.", "success");
          navigate("sinkronisasi");
        })
        .catch((error: unknown) => {
          const message = error instanceof Error ? error.message : "Masuk dengan Google gagal.";
          updateSync({ lastError: message });
          toast(message, "danger");
        });
      return;
    }
    const params = new URLSearchParams(window.location.search);
    if (!params.get("code") || !params.get("state") || !sessionStorage.getItem("libratamentum.oauth")) return;
    completeOAuth(getData().settings.sync, updateSync)
      .then((provider) => {
        if (provider) {
          toast("Akun tersambung.", "success");
          navigate("sinkronisasi");
        }
      })
      .catch((error: unknown) => {
        toast(error instanceof Error ? error.message : "Sambungan gagal.", "danger");
      });
  }, [getData, updateSync]);

  // Mesin sinkronisasi Google Drive: tarik tiap 8 detik saat tab terlihat, antrean dorong 2 detik.
  // Mesin selalu dimulai walau tab baru dimuat ulang; access token diambil ulang
  // dari cookie sesi server di dalam mesin.
  useEffect(() => {
    if (!settings.sync.enabled || settings.sync.provider !== "drive") return;
    stopEngine.current = startEngine({ getData, applySync, updateSync, saveSyncBase });
    return () => {
      stopEngine.current?.();
      stopEngine.current = null;
    };
  }, [settings.sync.enabled, settings.sync.provider, getData, applySync, updateSync, saveSyncBase]);

  // Tarik dan gabung saat aplikasi dibuka.
  useEffect(() => {
    if (syncStarted.current) return;
    syncStarted.current = true;
    const sync = getData().settings.sync;
    if (!sync.enabled || !sync.mergeOnOpen) return;
    if (!SYNCHRONIZED_PROVIDERS.includes(sync.provider)) return;
    // Google Drive memakai mesin baru (syncEngine) yang menarik sendiri saat tab terlihat.
    if (sync.provider === "drive") return;
    void online().then((connected) => {
      if (!connected) return;
      pullSync(sync, applySync, updateSync)
        .then((result) => {
          if (result.startsWith("Digabung.") && !result.endsWith("Sudah sama dengan cadangan di sana.")) {
            toast(`Sinkron: ${result}`);
          }
        })
        .catch((error: unknown) => {
          toast(error instanceof Error ? error.message : "Sinkronisasi gagal.", "danger");
        });
    });
  }, [getData, applySync, updateSync]);

  // Unggah saat halaman ditutup atau disembunyikan (best effort di peramban).
  useEffect(() => {
    const uploadOnClose = () => {
      if (hiddenUploadRef.current) return;
      const current = getData();
      const sync = current.settings.sync;
      if (!sync.enabled || !sync.uploadOnClose) return;
      if (!SYNCHRONIZED_PROVIDERS.includes(sync.provider)) return;
      // Google Drive diunggah mesin baru lewat flushPending saat tab disembunyikan.
      if (sync.provider === "drive") return;
      hiddenUploadRef.current = true;
      pushSync(sync, current, updateSync)
        .catch(() => {
          // Halaman mungkin sudah ditutup.
        })
        .finally(() => {
          window.setTimeout(() => {
            hiddenUploadRef.current = false;
          }, 1500);
        });
    };
    const onVisibility = () => {
      if (document.visibilityState === "hidden") uploadOnClose();
    };
    window.addEventListener("pagehide", uploadOnClose);
    document.addEventListener("visibilitychange", onVisibility);
    return () => {
      window.removeEventListener("pagehide", uploadOnClose);
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [getData, updateSync]);

  // Beri tahu mesin sinkronisasi Google bila data lokal berubah (bukan dari mesin sendiri).
  useEffect(() => {
    if (!settings.sync.enabled || settings.sync.provider !== "drive") return;
    const signature = syncContentSignature(data);
    const previous = syncSignatureRef.current;
    syncSignatureRef.current = signature;
    if (isFromSync(data)) return;
    // Hanya perubahan isi yang benar-benar berbeda yang dianggap perubahan lokal;
    // perubahan setelan perangkat atau hasil tarik cloud tidak boleh memicu unggahan.
    if (previous !== "" && previous !== signature) markLocalChange();
  }, [data, isFromSync, settings.sync.enabled, settings.sync.provider]);

  // Cadangan otomatis ke folder pilihan dengan jeda 30 detik. Izin folder hanya
  // dicek lewat queryPermission; prompt izin tidak pernah muncul saat halaman dimuat.
  useEffect(() => {
    if (!settings.autoBackup || !settings.backupFolder) return;
    const key = backupKey(data);
    if (key === lastBackupRef.current) return;
    const timer = window.setTimeout(async () => {
      const current = getData();
      if (!current.settings.autoBackup || !current.settings.backupFolder) return;
      if (!(await hasFolderPermission("backup"))) {
        if (!backupPausedRef.current) {
          backupPausedRef.current = true;
          // Browser baru mau meminta izin sesudah ada ketukan, jadi minta pada ketukan berikutnya.
          window.addEventListener("click", () => {
            void writeToFolder("backup", "libratamentum-cadangan.json", exportJson(getData())).then((written) => {
              if (written) updateSettings({ lastBackupAt: Date.now(), backupDocUri: written });
            });
          }, { once: true });
          toast("Izin folder cadangan perlu diperbarui. Ketuk layar lalu izinkan.", "info");
        }
        return;
      }
      backupPausedRef.current = false;
      const written = await writeToFolder("backup", "libratamentum-cadangan.json", exportJson(current), undefined, {
        prompt: false,
      });
      if (written) {
        lastBackupRef.current = key;
        updateSettings({ lastBackupAt: Date.now(), backupDocUri: written });
      }
    }, BACKUP_DEBOUNCE);
    return () => window.clearTimeout(timer);
  }, [data, settings.autoBackup, settings.backupFolder, getData, updateSettings]);

  useEffect(() => {
    const flush = () => {
      const current = getData();
      if (!current.settings.autoBackup || !current.settings.backupFolder) return;
      const key = backupKey(current);
      if (key === lastBackupRef.current) return;
      lastBackupRef.current = key;
      void (async () => {
        // Saat halaman ditutup cukup cek izin; jangan memunculkan prompt.
        if (!(await hasFolderPermission("backup"))) return;
        const written = await writeToFolder(
          "backup",
          "libratamentum-cadangan.json",
          exportJson(current),
          undefined,
          { prompt: false },
        );
        if (written) updateSettings({ lastBackupAt: Date.now(), backupDocUri: written });
      })();
    };
    const onVisibility = () => {
      if (document.visibilityState === "hidden") flush();
    };
    window.addEventListener("pagehide", flush);
    document.addEventListener("visibilitychange", onVisibility);
    return () => {
      window.removeEventListener("pagehide", flush);
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [getData, updateSettings]);

  let screen = <NotFoundScreen />;
  switch (route.name) {
    case "library":
      screen = <LibraryScreen />;
      break;
    case "book":
      screen = <BookView bookId={route.id} />;
      break;
    case "editor":
      screen = <EditorScreen chapterId={route.id} />;
      break;
    case "history":
      screen = <HistoryScreen chapterId={route.id} />;
      break;
    case "search":
      screen = <SearchScreen />;
      break;
    case "stats":
      screen = <StatsScreen />;
      break;
    case "trash":
      screen = <TrashScreen />;
      break;
    case "settings":
      screen = <SettingsScreen />;
      break;
    case "sync":
      screen = <SyncScreen />;
      break;
    case "fontpacks":
      screen = <FontPacksScreen />;
      break;
    default:
      screen = <NotFoundScreen />;
  }

  return (
    <>
      <Shell>{screen}</Shell>
      <Toasts />
    </>
  );
}
