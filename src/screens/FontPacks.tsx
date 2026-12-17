import { useCallback, useEffect, useState } from "react";
import { CloudOff } from "lucide-react";
import { TopBar } from "../components/TopBar";
import {
  customFonts,
  fetchCatalog,
  installPack,
  loadExportFontCss,
  loadPreviewFont,
  packSize,
  type ExportFontOption,
  type FontPack,
} from "../lib/fonts";
import {
  EASE_SOFT,
  EASE_STANDARD,
  entranceStyle,
  useEntranceGate,
  useReducedMotion,
} from "../lib/motion";
import { back } from "../lib/router";
import { useStore } from "../lib/store";
import { toast } from "../lib/toast";

function PackPreview({
  pack,
  installed,
}: {
  pack: FontPack;
  installed: ExportFontOption[];
}) {
  const [family, setFamily] = useState<string | null>(null);
  const installedKey = installed
    .find((font) => pack.fonts.some((name) => name.toLowerCase() === font.label.toLowerCase()))
    ?.key;
  const packKey = pack.key;
  const namesKey = pack.fonts.join("|");

  useEffect(() => {
    let alive = true;
    (async () => {
      if (installedKey) {
        try {
          const css = await loadExportFontCss(installedKey);
          if (alive && css !== "serif") {
            setFamily(css);
            return;
          }
        } catch {
          // Coba pratinjau bawaan.
        }
      }
      const preview = await loadPreviewFont(packKey);
      if (alive) setFamily(preview);
    })();
    return () => {
      alive = false;
    };
  }, [installedKey, packKey, namesKey]);

  return (
    <p className="pack-preview" style={family ? { fontFamily: `${family}, Georgia, serif` } : undefined}>
      Menulis adalah cara berpikir. Libratamentum menemanimu.
    </p>
  );
}

export function FontPacksScreen() {
  const { data, updateSettings } = useStore();
  const reduced = useReducedMotion();
  const [packs, setPacks] = useState<FontPack[]>([]);
  const [installed, setInstalled] = useState<ExportFontOption[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [offline, setOffline] = useState(false);
  const [progress, setProgress] = useState<Record<string, number>>({});

  const screenEntrance = useEntranceGate(
    { key: "fontpacks", maxIndex: 1, duration: 220, stagger: 12, tail: 50 },
    reduced,
  );
  const packEntrance = useEntranceGate(
    { key: packs.map((pack) => pack.key).join(",") || "empty", maxIndex: 4, duration: 250, stagger: 14, tail: 60 },
    reduced,
  );
  const installedEntrance = useEntranceGate(
    { key: installed.map((font) => font.key).join(",") || "none", maxIndex: 1, duration: 220, stagger: 12, tail: 50 },
    reduced,
  );

  const refreshInstalled = useCallback(async () => {
    try {
      setInstalled(await customFonts());
    } catch {
      setInstalled([]);
    }
  }, []);

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    setOffline(false);
    if (typeof navigator !== "undefined" && navigator.onLine === false) {
      setOffline(true);
      setLoading(false);
      return;
    }
    try {
      const catalog = await fetchCatalog();
      setPacks(catalog);
      setOffline(false);
      setLoadError(null);
    } catch (error) {
      const message = error instanceof Error ? error.message : "Katalog paket tidak bisa diunduh.";
      if (message.includes("offline") || (typeof navigator !== "undefined" && navigator.onLine === false)) {
        setOffline(true);
      } else {
        setLoadError(message);
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
    void refreshInstalled();
  }, [load, refreshInstalled]);

  const download = async (pack: FontPack) => {
    if (typeof navigator !== "undefined" && navigator.onLine === false) {
      setOffline(true);
      return;
    }
    setProgress((prev) => ({ ...prev, [pack.key]: 0 }));
    try {
      await installPack(pack, (value) => {
        setProgress((prev) => ({ ...prev, [pack.key]: value }));
      });
      await refreshInstalled();
      toast(`Paket ${pack.label} terpasang.`, "success");
    } catch (error) {
      const message = error instanceof Error ? error.message : "Paket font gagal dipasang.";
      if (message.includes("offline") || (typeof navigator !== "undefined" && navigator.onLine === false)) {
        setOffline(true);
      } else {
        setLoadError(message);
        toast(message, "danger");
      }
    } finally {
      setProgress((prev) => {
        const next = { ...prev };
        delete next[pack.key];
        return next;
      });
    }
  };

  const enter = (play: boolean, index: number, from: "TOP" | "START" | "END" | "BOTTOM", distance: number, duration: number, stagger: number, maxIndex: number, easing: string) =>
    reduced
      ? undefined
      : entranceStyle(play, { index, from, distance, duration, easing, stagger, maxIndex });

  return (
    <div className="page page--medium">
      <TopBar title="Paket font" subtitle="Unduhan, sekali pasang" onBack={() => back()} />

      <div className="page-body stack">
        <p
          className="intro-text enter"
          style={enter(screenEntrance, 0, "TOP", 8, 200, 12, 1, EASE_STANDARD)}
        >
          Libratamentum tetap offline. Internet hanya dipakai saat kamu menekan Unduh. Setelah terpasang, font langsung bisa
          dipakai di editor dan ekspor.
        </p>

        {offline ? (
          <section className="card card--pad enter" style={enter(screenEntrance, 1, "BOTTOM", 8, 200, 12, 1, EASE_SOFT)}>
            <div className="offline-title">
              <CloudOff size={19} />
              <h3 className="card-title">Kamu sedang offline</h3>
            </div>
            <p className="card-text">
              Unduh paket font butuh internet. Nyalakan WiFi atau data seluler dulu, lalu coba lagi.
            </p>
            <div className="button-col">
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => toast("Nyalakan WiFi atau data seluler di perangkatmu, lalu tekan Coba lagi.")}
              >
                Buka pengaturan jaringan
              </button>
              <button type="button" className="btn btn-secondary" onClick={() => void load()}>
                Coba lagi
              </button>
            </div>
          </section>
        ) : loading ? (
          <p
            className="loading-text enter"
            style={enter(screenEntrance, 1, "BOTTOM", 8, 200, 12, 1, EASE_SOFT)}
          >
            Memuat katalog…
          </p>
        ) : (
          packs.map((pack, index) => {
            const value = progress[pack.key];
            const allInstalled = pack.fonts.every((name) =>
              installed.some((font) => font.label.toLowerCase() === name.toLowerCase()),
            );
            return (
              <section
                key={pack.key}
                className="card card--pad pack-card enter"
                style={enter(packEntrance, index, "BOTTOM", 12, 250, 14, 4, EASE_SOFT)}
              >
                <h3 className="card-title">{pack.label}</h3>
                <p className="card-text">{pack.detail}</p>
                <p className="pack-meta">
                  {pack.fonts.join(" · ")}
                  {pack.bytes > 0 ? `  •  ${packSize(pack.bytes)}` : ""}
                </p>
                <PackPreview pack={pack} installed={installed} />
                {value !== undefined ? (
                  <div className="pack-progress">
                    <div className="progress" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(value * 100)}>
                      <div className="progress-fill" style={{ width: `${Math.round(value * 100)}%` }} />
                    </div>
                    <p className="hint">Mengunduh {Math.round(value * 100)}%</p>
                  </div>
                ) : allInstalled ? (
                  <p className="pack-installed">Terpasang</p>
                ) : (
                  <button type="button" className="btn btn-primary btn-block" onClick={() => void download(pack)}>
                    Unduh
                  </button>
                )}
              </section>
            );
          })
        )}

        {loadError && !loading ? (
          <section
            className="card card--pad enter"
            style={enter(packEntrance, 0, "BOTTOM", 12, 250, 14, 4, EASE_SOFT)}
          >
            <h3 className="card-title">Gagal memuat</h3>
            <p className="card-text">{loadError}</p>
            <button type="button" className="btn btn-secondary btn-block" onClick={() => void load()}>
              Coba lagi
            </button>
          </section>
        ) : null}

        {installed.length > 0 ? (
          <>
            <h2
              className="section-label enter"
              style={enter(installedEntrance, 0, "START", 8, 200, 12, 1, EASE_STANDARD)}
            >
              FONT TERPASANG
            </h2>
            <section
              className="card card--pad enter"
              style={enter(installedEntrance, 1, "BOTTOM", 10, 220, 12, 1, EASE_SOFT)}
            >
              <div className="installed-list">
                {installed.map((font) => (
                  <button
                    key={font.key}
                    type="button"
                    className={`installed-row${data.settings.exportFont === font.key ? " installed-row--active" : ""}`}
                    onClick={() => {
                      updateSettings({ exportFont: font.key });
                      toast(`Huruf ekspor: ${font.label}.`, "success");
                    }}
                  >
                    {font.label}
                  </button>
                ))}
              </div>
              <p className="hint">Ketuk untuk memakai font ini di PDF, EPUB, dan gambar.</p>
            </section>
          </>
        ) : null}
      </div>
    </div>
  );
}

export { back };
