import { useEffect, useState } from "react";
import { Check, Download, Loader2, RefreshCw, Trash2 } from "lucide-react";
import { useStore } from "../lib/store";
import {
  fetchCatalog,
  installPack,
  installedFonts,
  packSize,
  removePack,
  type FontPack,
  type PackFont,
} from "../lib/fonts";
import { toast } from "../lib/toast";

/**
 * Paket font dari rilis GitHub. Katalog hanya dimuat saat tombol ditekan,
 * dan berkas paket hanya diunduh saat tombol Unduh ditekan.
 */
export function FontPacksSection() {
  const { data, actions } = useStore();
  const [fonts, setFonts] = useState<PackFont[]>([]);
  const [packs, setPacks] = useState<FontPack[] | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [progress, setProgress] = useState<Record<string, number>>({});

  const refresh = async () => {
    try {
      setFonts(await installedFonts());
    } catch {
      setError("Simpanan font tidak bisa dibaca di peramban ini.");
    }
  };

  useEffect(() => {
    void refresh();
  }, []);

  const loadCatalog = async () => {
    setLoading(true);
    setError("");
    try {
      setPacks(await fetchCatalog());
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Katalog paket tidak bisa diunduh.");
    } finally {
      setLoading(false);
    }
  };

  const download = async (pack: FontPack) => {
    setError("");
    setProgress((current) => ({ ...current, [pack.key]: 0 }));
    try {
      const added = await installPack(pack, (value) =>
        setProgress((current) => ({ ...current, [pack.key]: value })),
      );
      await refresh();
      toast(`${added.length} font terpasang.`, "success");
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Paket font gagal dipasang.");
    } finally {
      setProgress((current) => {
        const next = { ...current };
        delete next[pack.key];
        return next;
      });
    }
  };

  const removeAll = async (pack: FontPack) => {
    try {
      const removed = fonts.filter((font) => font.packKey === pack.key);
      await removePack(pack.key);
      if (removed.some((font) => font.family === data.settings.customFont)) {
        actions.updateSettings({ customFont: "" });
      }
      await refresh();
      toast(`Font ${pack.label} dihapus.`, "danger");
    } catch {
      setError("Font tidak bisa dihapus.");
    }
  };

  const selected = data.settings.customFont;

  return (
    <section className="settings-section">
      <header className="settings-head">
        <h2>Paket font</h2>
        <p className="hint">
          Unduh paket font sekali, lalu pakai tanpa internet. Berkas dibaca dari rilis GitHub
          Tinta dan disimpan di peramban ini.
        </p>
      </header>

      <div className="setting-row setting-row--toggle">
        <div className="setting-copy">
          <span className="setting-title">Huruf naskah</span>
          <span className="setting-desc">
            Berlaku untuk editor dan riwayat. Font unduhan menggantikan pilihan Serif, Sans, dan
            Mono.
          </span>
        </div>
        <div className="installed-fonts" role="group" aria-label="Pilih huruf naskah">
          <button
            type="button"
            className={`chip${selected === "" ? " is-active" : ""}`}
            onClick={() => actions.updateSettings({ customFont: "" })}
            aria-pressed={selected === ""}
          >
            Bawaan
          </button>
          {fonts.map((font) => (
            <button
              key={font.family}
              type="button"
              className={`chip${selected === font.family ? " is-active" : ""}`}
              onClick={() => actions.updateSettings({ customFont: font.family })}
              aria-pressed={selected === font.family}
            >
              {font.family}
            </button>
          ))}
        </div>
      </div>

      <div className="font-pack-actions">
        <button type="button" className="btn btn-sm" onClick={loadCatalog} disabled={loading}>
          {loading ? <Loader2 size={15} className="spin" /> : <RefreshCw size={15} />}
          {packs ? "Muat ulang daftar" : "Muat daftar paket"}
        </button>
        <span className="font-pack-note">
          Internet hanya dipakai saat memuat daftar dan mengunduh paket.
        </span>
      </div>

      {error ? <p className="form-error">{error}</p> : null}

      {packs ? (
        <div className="font-pack-list">
          {packs.map((pack) => {
            const installed = fonts.filter((font) => font.packKey === pack.key);
            const allInstalled = pack.fonts.length > 0 && installed.length >= pack.fonts.length;
            const value = progress[pack.key];
            const sample = installed[0]?.family;
            return (
              <article className="font-pack" key={pack.key}>
                <div className="font-pack-head">
                  <div>
                    <h3>{pack.label}</h3>
                    <p>{pack.detail}</p>
                  </div>
                  {allInstalled ? (
                    <span className="font-pack-done">
                      <Check size={14} /> Terpasang
                    </span>
                  ) : (
                    <span className="font-pack-size">{packSize(pack.bytes)}</span>
                  )}
                </div>
                <p
                  className="font-pack-preview"
                  style={sample ? { fontFamily: `"${sample}", serif` } : undefined}
                >
                  Menulis adalah cara berpikir. Tinta menemanimu.
                </p>
                <p className="font-pack-fonts">{pack.fonts.join(" · ")}</p>
                {value !== undefined ? (
                  <div className="font-pack-progress">
                    <div className="font-pack-bar">
                      <span style={{ width: `${Math.round(value * 100)}%` }} />
                    </div>
                    <span>Mengunduh {Math.round(value * 100)}%</span>
                  </div>
                ) : (
                  <div className="font-pack-buttons">
                    {!allInstalled ? (
                      <button
                        type="button"
                        className="btn btn-sm btn-primary"
                        onClick={() => void download(pack)}
                      >
                        <Download size={15} />
                        Unduh
                      </button>
                    ) : null}
                    {installed.length > 0 ? (
                      <button
                        type="button"
                        className="btn btn-sm btn-danger-ghost"
                        onClick={() => void removeAll(pack)}
                      >
                        <Trash2 size={15} />
                        Hapus
                      </button>
                    ) : null}
                  </div>
                )}
              </article>
            );
          })}
        </div>
      ) : null}
    </section>
  );
}
