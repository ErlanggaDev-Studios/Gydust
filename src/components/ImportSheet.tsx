import { useEffect, useRef, useState } from "react";
import { CheckCircle2, FileUp, Loader2, TriangleAlert } from "lucide-react";
import { Modal } from "./Modal";
import { readImportFile, readImageList, formatFromFilename } from "../lib/import";
import { IMPORT_LIMITS, ImportError, type ImportDraft, type ImportFormat } from "../lib/import/types";
import { maxBytesFor } from "../lib/import/plain";
import type { OcrLanguage } from "../lib/import/ocr";
import { useStore } from "../lib/store";
import { countWords, formatNumber } from "../lib/text";
import { toast } from "../lib/toast";

interface ImportSheetProps {
  open: boolean;
  onClose: () => void;
  onOpenBook: (bookId: string) => void;
}

const IMPORT_KEY = "libratamentum.impor";
const ACCEPT =
  ".pdf,.docx,.epub,.html,.htm,.md,.markdown,.txt,image/png,image/jpeg,image/webp,application/pdf";

interface SeenImport {
  fingerprint: string;
  title: string;
  at: number;
}

function loadSeen(): SeenImport[] {
  try {
    const raw = window.localStorage.getItem(IMPORT_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw) as unknown;
    return Array.isArray(parsed) ? (parsed as SeenImport[]) : [];
  } catch {
    return [];
  }
}

function rememberImport(entry: SeenImport): void {
  try {
    const next = [...loadSeen().filter((item) => item.fingerprint !== entry.fingerprint), entry].slice(-200);
    window.localStorage.setItem(IMPORT_KEY, JSON.stringify(next));
  } catch {
    // Sidik impor hanya membantu mencegah impor ganda; abaikan bila penyimpanan penuh.
  }
}

const FORMAT_NAMES: Record<ImportFormat, string> = {
  pdf: "PDF",
  docx: "DOCX",
  epub: "EPUB",
  html: "HTML",
  markdown: "Markdown",
  txt: "TXT",
  image: "Gambar (OCR)",
};

export function ImportSheet({ open, onClose, onOpenBook }: ImportSheetProps) {
  const { data, importBook, appendImportedChapters } = useStore();
  const [step, setStep] = useState<"pick" | "reading" | "preview" | "done">("pick");
  const [error, setError] = useState("");
  const [progress, setProgress] = useState({ done: 0, total: 0 });
  const [draft, setDraft] = useState<ImportDraft | null>(null);
  const [title, setTitle] = useState("");
  const [author, setAuthor] = useState("");
  const [language, setLanguage] = useState<OcrLanguage>("ind+eng");
  const [destination, setDestination] = useState<string>("new");
  const [duplicate, setDuplicate] = useState<SeenImport | null>(null);
  const [force, setForce] = useState(false);
  const [saved, setSaved] = useState<{ bookId: string; title: string; chapters: number } | null>(null);
  const abortRef = useRef<AbortController | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!open) {
      abortRef.current?.abort();
      abortRef.current = null;
    } else {
      setStep("pick");
      setError("");
      setDraft(null);
      setSaved(null);
      setDuplicate(null);
      setForce(false);
      setDestination("new");
      setProgress({ done: 0, total: 0 });
    }
  }, [open]);

  const runImport = async (files: File[]) => {
    if (files.length === 0) return;
    setError("");
    setDraft(null);
    setDuplicate(null);
    setForce(false);
    const formats = files.map((file) => formatFromFilename(file.name));
    if (formats.some((format) => format === null)) {
      setError("Format berkas tidak didukung. Pakai PDF, DOCX, EPUB, HTML, Markdown, TXT, atau gambar PNG/JPG/WebP.");
      return;
    }
    const allImages = formats.every((format) => format === "image");
    if (files.length > 1 && !allImages) {
      setError("Pilih satu berkas untuk format dokumen, atau beberapa gambar sekaligus untuk OCR.");
      return;
    }
    if (allImages && files.length > IMPORT_LIMITS.ocrPages) {
      setError(`Terlalu banyak gambar (maksimal ${IMPORT_LIMITS.ocrPages} gambar per impor).`);
      return;
    }
    for (const file of files) {
      const format = formatFromFilename(file.name)!;
      if (file.size > maxBytesFor(format)) {
        const mb = Math.round(maxBytesFor(format) / (1024 * 1024));
        setError(`Berkas “${file.name}” terlalu besar (batas ${mb} MB untuk format ini).`);
        return;
      }
    }
    const controller = new AbortController();
    abortRef.current = controller;
    setStep("reading");
    setProgress({ done: 0, total: files.length });
    try {
      let result: ImportDraft;
      if (allImages) {
        const list = await Promise.all(files.map(async (file) => ({ name: file.name, bytes: new Uint8Array(await file.arrayBuffer()) })));
        result = await readImageList(list, {
          language,
          signal: controller.signal,
          onProgress: (done, total) => setProgress({ done, total }),
        });
      } else {
        const file = files[0];
        const bytes = new Uint8Array(await file.arrayBuffer());
        result = await readImportFile(file.name, bytes, {
          language,
          signal: controller.signal,
          onProgress: (done, total) => setProgress({ done, total }),
        });
      }
      if (controller.signal.aborted) return;
      const seen = loadSeen().find((item) => result.fingerprint && item.fingerprint === result.fingerprint);
      setDraft(result);
      setTitle(result.title);
      setAuthor(result.author);
      setDuplicate(seen ?? null);
      setStep("preview");
    } catch (cause) {
      if (controller.signal.aborted || (cause instanceof DOMException && cause.name === "AbortError")) {
        setStep("pick");
        toast("Impor dibatalkan.");
        return;
      }
      const message = cause instanceof ImportError || cause instanceof Error ? cause.message : "Berkas gagal diimpor.";
      setError(message);
      setStep("pick");
    } finally {
      if (abortRef.current === controller) abortRef.current = null;
    }
  };

  const cancelRead = () => {
    abortRef.current?.abort();
    abortRef.current = null;
    setStep("pick");
    setProgress({ done: 0, total: 0 });
  };

  const save = () => {
    if (!draft) return;
    try {
      let bookId: string;
      let chapters = draft.chapters.length;
      if (destination === "new") {
        bookId = importBook({
          title,
          author,
          coverImage: draft.coverImage,
          coverSource: draft.coverSource,
          chapters: draft.chapters,
        });
      } else {
        chapters = appendImportedChapters(destination, draft.chapters);
        bookId = destination;
      }
      if (draft.fingerprint) rememberImport({ fingerprint: draft.fingerprint, title: title.trim() || draft.title, at: Date.now() });
      const target = data.books.find((book) => book.id === bookId && book.deletedAt === null);
      setSaved({ bookId, title: target?.title ?? (title.trim() || draft.title), chapters });
      setStep("done");
      toast(destination === "new" ? "Buku hasil impor tersimpan." : "Bab hasil impor ditambahkan.", "success");
    } catch (cause) {
      const message = cause instanceof Error ? cause.message : "Buku gagal disimpan.";
      setError(message);
      toast(message, "danger");
    }
  };

  const totalWords = draft ? draft.chapters.reduce((sum, chapter) => sum + countWords(chapter.body), 0) : 0;
  const busy = step === "reading";

  return (
    <Modal
      open={open}
      onClose={() => {
        if (!busy) onClose();
      }}
      sheet
      size="lg"
      title="Impor buku & naskah"
      description="PDF, DOCX, EPUB, HTML, Markdown, TXT, atau gambar dengan OCR lokal"
      footer={
        step === "preview" && draft ? (
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setStep("pick")}>
              Pilih berkas lain
            </button>
            <button
              type="button"
              className="btn btn-primary"
              disabled={duplicate !== null && !force}
              onClick={save}
            >
              {destination === "new" ? "Simpan sebagai buku" : "Tambahkan bab"}
            </button>
          </>
        ) : step === "done" ? (
          <button type="button" className="btn btn-primary" onClick={onClose}>
            Selesai
          </button>
        ) : busy ? (
          <button type="button" className="btn btn-secondary" onClick={cancelRead}>
            Batal
          </button>
        ) : undefined
      }
    >
      {step === "pick" ? (
        <div className="export-format-step">
          <div className="import-pick">
            <button type="button" className="btn btn-primary" onClick={() => inputRef.current?.click()}>
              <FileUp size={17} />
              Pilih berkas
            </button>
            <p className="hint">
              Batas: teks/Markdown/HTML {IMPORT_LIMITS.textBytes / (1024 * 1024)} MB, DOCX/EPUB/PDF{" "}
              {IMPORT_LIMITS.packageBytes / (1024 * 1024)} MB, gambar {IMPORT_LIMITS.imageBytes / (1024 * 1024)} MB
              (maksimal {IMPORT_LIMITS.ocrPages} gambar sekaligus). Semua diproses di perangkat ini.
            </p>
            <label className="field">
              <span className="field-label">Bahasa OCR gambar</span>
              <select
                className="text-input"
                value={language}
                onChange={(event) => setLanguage(event.target.value as OcrLanguage)}
              >
                <option value="ind+eng">Indonesia + Inggris</option>
                <option value="ind">Indonesia</option>
                <option value="eng">Inggris</option>
              </select>
              <span className="field-hint">Hanya berlaku untuk gambar PNG/JPG/WebP. Tulisan tangan tidak dikenali.</span>
            </label>
          </div>
          {error ? (
            <div className="missing-card" role="alert">
              <TriangleAlert size={18} />
              <div>
                <p className="missing-title">Impor gagal</p>
                <p className="hint">{error}</p>
              </div>
            </div>
          ) : null}
          <input
            ref={inputRef}
            type="file"
            accept={ACCEPT}
            multiple
            hidden
            onChange={(event) => {
              const files = Array.from(event.target.files ?? []);
              event.target.value = "";
              void runImport(files);
            }}
          />
        </div>
      ) : null}

      {step === "reading" ? (
        <div className="export-busy">
          <Loader2 size={18} className="spin" />
          <span>
            {progress.total > 0
              ? `Membaca berkas ${Math.min(progress.done + (progress.done < progress.total ? 1 : 0), progress.total)} dari ${progress.total}…`
              : "Membaca berkas…"}
          </span>
        </div>
      ) : null}

      {step === "preview" && draft ? (
        <div className="export-format-step import-preview">
          <div className="import-preview-head">
            {draft.coverImage ? (
              <img className="import-cover" src={draft.coverImage} alt="Sampul hasil ekstraksi" />
            ) : null}
            <div className="import-preview-meta">
              <p className="hint">
                {FORMAT_NAMES[draft.format]} · {draft.fileName} · {formatNumber(totalWords)} kata ·{" "}
                {draft.chapters.length} bab
              </p>
            </div>
          </div>
          {draft.warnings.length > 0 ? (
            <div className="missing-card">
              <TriangleAlert size={18} />
              <div>
                <p className="missing-title">Yang perlu diketahui</p>
                {draft.warnings.map((warning) => (
                  <p key={warning} className="hint">
                    {warning}
                  </p>
                ))}
              </div>
            </div>
          ) : null}
          {duplicate ? (
            <div className="missing-card">
              <TriangleAlert size={18} />
              <div>
                <p className="missing-title">Berkas ini pernah diimpor</p>
                <p className="hint">
                  “{duplicate.title}” diimpor {new Date(duplicate.at).toLocaleDateString("id-ID")}. Periksa dulu
                  supaya tidak ada buku ganda.
                </p>
                <label className="switch-row">
                  <span>
                    <span className="switch-title">Tetap impor</span>
                    <span className="switch-detail">Saya yakin ingin membuat salinan baru.</span>
                  </span>
                  <input
                    type="checkbox"
                    className="switch"
                    checked={force}
                    onChange={(event) => setForce(event.target.checked)}
                  />
                </label>
              </div>
            </div>
          ) : null}
          <label className="field">
            <span className="field-label">Judul buku</span>
            <input className="text-input" value={title} maxLength={IMPORT_LIMITS.titleChars} onChange={(event) => setTitle(event.target.value)} />
          </label>
          <label className="field">
            <span className="field-label">Penulis (opsional)</span>
            <input className="text-input" value={author} onChange={(event) => setAuthor(event.target.value)} />
          </label>
          <div className="field">
            <span className="field-label">Tujuan</span>
            <select className="text-input" value={destination} onChange={(event) => setDestination(event.target.value)}>
              <option value="new">Buku baru</option>
              {data.books.filter((book) => book.deletedAt === null).map((book) => (
                <option key={book.id} value={book.id}>
                  Tambahkan ke: {book.title}
                </option>
              ))}
            </select>
            <span className="field-hint">
              {destination === "new"
                ? "Buku baru dibuat dengan bab-bab hasil impor."
                : "Bab hasil impor ditambahkan di akhir buku yang dipilih."}
            </span>
          </div>
          <div className="import-chapters">
            {draft.chapters.map((chapter, index) => (
              <div key={`${chapter.title}-${index}`} className="import-chapter">
                <span className="import-chapter-title">{chapter.title}</span>
                <span className="hint">
                  {formatNumber(countWords(chapter.body))} kata · {chapter.body.split("\n").length} baris
                </span>
              </div>
            ))}
          </div>
          {error ? <p className="hint hint-danger">{error}</p> : null}
        </div>
      ) : null}

      {step === "done" && saved ? (
        <div className="export-done">
          <CheckCircle2 size={40} className="export-done-icon" />
          <h3 className="export-done-title">Impor selesai</h3>
          <p className="export-done-file">{saved.title}</p>
          <p className="hint">
            {saved.chapters} bab tersimpan dan ikut sinkronisasi, cadangan, riwayat, serta ekspor seperti buku biasa.
          </p>
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => {
              onOpenBook(saved.bookId);
              onClose();
            }}
          >
            Buka buku
          </button>
        </div>
      ) : null}
    </Modal>
  );
}
