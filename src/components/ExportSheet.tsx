import { useEffect, useMemo, useState } from "react";
import {
  AlignLeft,
  BookOpen,
  CheckCircle2,
  FileText,
  FileType2,
  Globe,
  Hash,
  Image as ImageIcon,
  Loader2,
  TriangleAlert,
} from "lucide-react";
import type { ExportDocument } from "../lib/canvas";
import {
  EXPORT_FORMATS,
  buildExport,
  documentHasContent,
  documentStats,
  estimateImageCount,
  exportFormat,
  type ExportFormatKey,
} from "../lib/export";
import {
  allExportFonts,
  defaultExportFontKey,
  fontLabel,
  missingGlyphs,
  type ExportFontOption,
} from "../lib/fonts";
import { getFolder, writeToFolder } from "../lib/folders";
import { EASE_OUT, EASE_SOFT, EASE_STANDARD, useReducedMotion } from "../lib/motion";
import { useStore } from "../lib/store";
import { formatNumber, downloadBlob, slugify } from "../lib/text";
import { toast } from "../lib/toast";
import { Modal } from "./Modal";

interface ExportSheetProps {
  open: boolean;
  doc: ExportDocument | null;
  onClose: () => void;
}

const FORMAT_ICONS: Record<ExportFormatKey, typeof FileText> = {
  pdf: FileText,
  docx: FileType2,
  epub: BookOpen,
  html: Globe,
  png: ImageIcon,
  markdown: Hash,
  text: AlignLeft,
};

function formatSubtitle(doc: ExportDocument | null): string {
  if (!doc || !documentHasContent(doc)) return "Belum ada naskah untuk diekspor.";
  const stats = documentStats(doc);
  if (stats.chapters <= 1) return `${formatNumber(stats.words)} kata · 7 format`;
  return `${formatNumber(stats.chapters)} bab · ${formatNumber(stats.words)} kata · 7 format`;
}

export function ExportSheet({ open, doc, onClose }: ExportSheetProps) {
  const { data, updateSettings } = useStore();
  const settings = data.settings;
  const reduced = useReducedMotion();
  const [step, setStep] = useState<"format" | "font">("format");
  const [fonts, setFonts] = useState<ExportFontOption[]>([]);
  const [fontKey, setFontKey] = useState(defaultExportFontKey());
  const [remember, setRemember] = useState(false);
  const [currentFormat, setCurrentFormat] = useState<ExportFormatKey>("pdf");
  const [busy, setBusy] = useState(false);
  const [busyText, setBusyText] = useState("Menyiapkan berkas…");
  const [done, setDone] = useState<{ filename: string; folder: boolean; images?: number } | null>(null);
  const [error, setError] = useState("");
  const [missing, setMissing] = useState<string[]>([]);
  const [checking, setChecking] = useState(false);
  const [showTip, setShowTip] = useState(false);
  const [showHelp, setShowHelp] = useState(false);

  const locked = settings.exportFont !== "ask";
  const hasContent = Boolean(doc && documentHasContent(doc));

  useEffect(() => {
    if (!open) return;
    setStep("format");
    setCurrentFormat("pdf");
    setBusy(false);
    setDone(null);
    setError("");
    setMissing([]);
    setShowTip(false);
    setShowHelp(false);
    setRemember(false);
    const initial = settings.exportFont !== "ask" ? settings.exportFont : defaultExportFontKey();
    setFontKey(initial);
    let alive = true;
    allExportFonts().then((list) => {
      if (!alive) return;
      setFonts(list);
      if (!list.some((font) => font.key === initial)) setFontKey(list[0]?.key ?? initial);
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  // Tampilkan tip huruf ekspor sekali saat pertama kali masuk langkah huruf.
  useEffect(() => {
    if (!open || step !== "font") return;
    if (!settings.seenExportFontTip) setShowTip(true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, step]);

  const allText = useMemo(
    () => (doc ? doc.sections.map((section) => section.body).join("\n") : ""),
    [doc],
  );

  useEffect(() => {
    if (!open || step !== "font" || !hasContent) return;
    let alive = true;
    setChecking(true);
    setMissing([]);
    missingGlyphs(fontKey, allText)
      .then((list) => {
        if (alive) setMissing(list);
      })
      .catch(() => {
        if (alive) setMissing([]);
      })
      .finally(() => {
        if (alive) setChecking(false);
      });
    return () => {
      alive = false;
    };
  }, [open, step, fontKey, allText, hasContent, fonts]);

  const dismissTip = (help: boolean) => {
    setShowTip(false);
    if (help) setShowHelp(true);
    if (!settings.seenExportFontTip) updateSettings({ seenExportFontTip: true });
  };

  const runExport = async (formatKey: ExportFormatKey, chosenFont: string, rememberChoice: boolean) => {
    if (!doc || !hasContent) return;
    setBusy(true);
    setBusyText("Menyiapkan berkas…");
    setError("");
    setCurrentFormat(formatKey);
    try {
      if (rememberChoice) updateSettings({ exportFont: chosenFont });
      const label = fontLabel(fonts.length > 0 ? fonts : await allExportFonts(), chosenFont);
      const result = await buildExport(doc, formatKey, chosenFont, label);
      const folder = await getFolder("export");
      let savedToFolder = false;
      if (folder) {
        const written = await writeToFolder("export", result.filename, result.blob, folder);
        savedToFolder = written !== null;
      }
      if (!savedToFolder) downloadBlob(result.filename, result.blob);
      setDone({ filename: result.filename, folder: savedToFolder, images: result.imageCount });
    } catch (cause) {
      const message = cause instanceof Error ? cause.message : "Berkas ekspor gagal dibuat.";
      setError(message);
      toast(message, "danger");
    } finally {
      setBusy(false);
    }
  };

  const backToFormat = () => {
    setDone(null);
    setError("");
    setStep("format");
  };

  const chooseFormat = (formatKey: ExportFormatKey) => {
    if (!hasContent || busy) return;
    setCurrentFormat(formatKey);
    if (locked) {
      void runExport(formatKey, settings.exportFont, false);
    } else {
      setStep("font");
    }
  };

  const onFormatClick = (formatKey: ExportFormatKey) => {
    if (!hasContent || busy) return;
    if (!settings.seenExportFontTip && step === "format" && !locked) {
      setCurrentFormat(formatKey);
      setStep("font");
      return;
    }
    chooseFormat(formatKey);
  };

  const subtitle =
    step === "format"
      ? formatSubtitle(doc)
      : `Hanya dipakai di berkas ekspor`;
  const title = step === "format" ? "Ekspor" : `Huruf untuk ${exportFormat(currentFormat).label}`;
  const missingWarning = step === "font" && missing.length > 0;

  const formatLabelText = fontLabel(fonts, settings.exportFont);
  const savedFolderName = settings.exportFolder.trim();

  return (
    <>
      <Modal
        open={open}
        onClose={onClose}
        sheet
        size="lg"
        title={title}
        description={subtitle}
        headerAction={
          step === "font" && !busy ? (
            <button
              type="button"
              className="btn btn-ghost btn-sm sheet-back"
              onClick={backToFormat}
              aria-label="Kembali ke pilihan format"
            >
              Kembali
            </button>
          ) : null
        }
        footer={
          done ? (
            <button type="button" className="btn btn-primary" onClick={onClose}>
              Selesai
            </button>
          ) : step === "font" ? (
            <>
              <button
                type="button"
                className="btn btn-secondary"
                onClick={backToFormat}
                disabled={busy}
              >
                Kembali
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={busy || checking || !hasContent}
                onClick={() => void runExport(currentFormat, fontKey, remember)}
              >
                {busy ? "Menyiapkan…" : missingWarning ? "Tetap ekspor" : "Ekspor"}
              </button>
            </>
          ) : undefined
        }
      >
        {done ? (
          <div className="export-done">
            <CheckCircle2 size={40} className="export-done-icon" />
            <h3 className="export-done-title">Berkas tersimpan</h3>
            <p className="export-done-file">{done.filename}</p>
            <p className="hint">
              {done.folder && savedFolderName
                ? `Disimpan ke folder ${savedFolderName}.`
                : "Tersimpan di folder Unduhan peramban."}
              {done.images && done.images > 1 ? ` Berisi ${done.images} gambar dalam satu ZIP.` : ""}
            </p>
          </div>
        ) : step === "format" ? (
          <div className="export-format-step">
            {locked && hasContent ? (
              <p className="export-note">
                Huruf terkunci: {formatLabelText}. Matikan “Tanya setiap ekspor” di Setelan untuk memilih ulang.
              </p>
            ) : null}
            {!hasContent ? (
              <p className="export-empty">Belum ada naskah untuk diekspor.</p>
            ) : (
              <div className="export-list">
                {EXPORT_FORMATS.map((format, index) => {
                  const Icon = FORMAT_ICONS[format.key];
                  let detail = format.detail;
                  if (format.key === "png" && doc) {
                    if (busy && currentFormat === "png") detail = "Menghitung panjang gambar…";
                    else {
                      const count = estimateImageCount(doc);
                      if (count > 1) detail = `Naskah panjang: ${count} gambar dalam satu ZIP`;
                    }
                  }
                  return (
                    <button
                      key={format.key}
                      type="button"
                      className="export-row enter"
                      disabled={busy}
                      onClick={() => onFormatClick(format.key)}
                      style={
                        reduced
                          ? undefined
                          : ({
                              "--enter-duration": "220ms",
                              "--enter-delay": `${Math.min(index + 3, 6) * 14}ms`,
                              "--enter-easing": EASE_SOFT,
                              "--enter-x": "0px",
                              "--enter-y": "10px",
                              "--enter-scale": 1,
                            } as React.CSSProperties)
                      }
                    >
                      <span className="export-row-icon">
                        <Icon size={20} />
                      </span>
                      <span className="export-row-text">
                        <span className="export-row-label">{format.label}</span>
                        <span className="export-row-detail">{detail}</span>
                      </span>
                    </button>
                  );
                })}
              </div>
            )}
            {busy ? (
              <div className="export-busy">
                <Loader2 size={18} className="spin" />
                <span>{busyText}</span>
              </div>
            ) : null}
            {error ? <p className="hint hint-danger">{error}</p> : null}
            <p className="hint export-folder-note">
              {savedFolderName
                ? `Berkas disimpan ke folder ${savedFolderName}.`
                : "Berkas diunduh ke folder Unduhan peramban."}
            </p>
          </div>
        ) : (
          <div className="export-font-step enter">
            <p className="export-note">
              Naskah, editor, dan setelan tampilan tidak berubah. Huruf ini hanya masuk ke berkas yang kamu simpan.
            </p>
            {missingWarning ? (
              <div className="missing-card">
                <TriangleAlert size={18} />
                <div>
                  <p className="missing-title">Huruf ini tidak punya {missing.length} karakter di naskahmu</p>
                  <p className="missing-example">Contoh: {missing.join(" ")}</p>
                  <p className="hint">Karakter itu bisa tampil sebagai kotak kosong. Pakai huruf lain, atau tetap ekspor.</p>
                </div>
              </div>
            ) : null}
            <div className="export-font-list">
              {fonts.map((font, index) => {
                const selected = font.key === fontKey;
                const recommended = font.bundled && font.key === defaultExportFontKey();
                return (
                  <button
                    key={font.key}
                    type="button"
                    className={`export-font-row${selected ? " export-font-row--selected" : ""}`}
                    onClick={() => setFontKey(font.key)}
                    style={
                      reduced
                        ? undefined
                        : ({
                            "--enter-duration": "220ms",
                            "--enter-delay": `${Math.min(index, 6) * 14}ms`,
                            "--enter-easing": EASE_SOFT,
                            "--enter-x": "-10px",
                            "--enter-y": "0px",
                            "--enter-scale": 1,
                          } as React.CSSProperties)
                    }
                  >
                    <span className="export-font-info">
                      <span className="export-font-label">{font.label}</span>
                      <span className="export-font-detail">
                        {recommended
                          ? "Disarankan · huruf buku, ikut disimpan di EPUB"
                          : font.custom
                            ? "Font milikmu"
                            : "Huruf buku bawaan"}
                      </span>
                    </span>
                    <span className={`radio-dot${selected ? " radio-dot--on" : ""}`} aria-hidden="true" />
                  </button>
                );
              })}
            </div>
            <p className="hint">
              Punya font sendiri? Impor berkas TTF atau OTF di Setelan → Huruf ekspor.
            </p>
            <label className="switch-row">
              <span>
                <span className="switch-title">Selalu pakai huruf ini</span>
                <span className="switch-detail">Ekspor berikutnya langsung memakai huruf ini tanpa bertanya.</span>
              </span>
              <input
                type="checkbox"
                className="switch"
                checked={remember}
                onChange={(event) => setRemember(event.target.checked)}
              />
            </label>
            {error ? <p className="hint hint-danger">{error}</p> : null}
            <p className="hint">
              DOCX dan HTML memakai huruf standar berkasnya. PDF, EPUB, dan gambar mengikuti huruf pilihan.
            </p>
          </div>
        )}
      </Modal>

      <Modal
        open={showTip}
        onClose={() => dismissTip(false)}
        title="Huruf ekspor"
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => dismissTip(true)}>
              Cara kerja
            </button>
            <button type="button" className="btn btn-primary" onClick={() => dismissTip(false)}>
              Mengerti
            </button>
          </>
        }
      >
        <p className="dialog-message">
          Mulai sekarang Libratamentum bertanya huruf setiap kali kamu mengekspor. Pilihan itu hanya berlaku untuk berkas
          ekspor — naskah dan tampilan editor tidak berubah. Kamu bisa mematikannya di Setelan → Huruf ekspor.
        </p>
      </Modal>

      <Modal
        open={showHelp}
        onClose={() => setShowHelp(false)}
        title="Cara kerja huruf ekspor"
        footer={
          <button type="button" className="btn btn-primary" onClick={() => setShowHelp(false)}>
            Mengerti
          </button>
        }
      >
        <ol className="help-list">
          <li>Huruf ekspor hanya dipakai saat membuat berkas. Naskah, editor, dan setelan tampilan tidak berubah.</li>
          <li>PDF, EPUB, dan gambar memakai bentuk huruf pilihanmu. EPUB menyimpan satu berkas huruf biasa.</li>
          <li>Word (DOCX) dan HTML memakai huruf standar berkasnya; huruf ekspor tidak berlaku di kedua format itu.</li>
          <li>
            Kamu bisa memakai lima huruf bawaan, memasang paket font, atau mengimpor font sendiri (maksimal 10).
            Jika “Tanya setiap ekspor” dimatikan, huruf terpilih langsung dipakai.
          </li>
        </ol>
        <p className="hint">
          Lima huruf bawaan berlisensi SIL Open Font License. Font milikmu tetap milikmu.
        </p>
      </Modal>
    </>
  );
}

export function exportDefaultName(title: string, extension: string): string {
  return `${slugify(title.trim() || "tanpa-judul")}.${extension}`;
}

export { EASE_STANDARD, EASE_OUT };
