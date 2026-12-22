/**
 * Titik masuk pembaca impor web: pilih pembaca sesuai format berkas.
 * Tahap 1 mendukung TXT, Markdown, dan HTML; format lain menyusul di tahap
 * berikutnya dengan kontrak [ImportDraft] yang sama.
 */

import { formatFromFilename, maxBytesFor, baseName, fingerprintBytes } from "./plain";
import { ImportError, type ImportDraft, type ImportFormat } from "./types";
import { decodeText, readTxtText } from "./text";
import { readMarkdownText } from "./markdown";
import { readHtmlText } from "./html";
import { readDocxBytes } from "./docx";
import { readEpubBytes } from "./epub";
import { readPdfBytes } from "./pdf";
import { readImageBytes, type OcrLanguage, type OcrRecognizer } from "./ocr";

export interface ReadImportOptions {
  /** Sidik berkas yang sudah dihitung pemanggil; kosong berarti dihitung di sini. */
  fingerprint?: string;
  /** Kemajuan baca halaman PDF atau OCR: halaman selesai dari total halaman. */
  onProgress?: (page: number, total: number) => void;
  /** Bahasa OCR gambar, bawaan Indonesia + Inggris. */
  language?: OcrLanguage;
  signal?: AbortSignal;
  /** Untuk test: mesin OCR tiruan. */
  recognize?: OcrRecognizer;
}

function checkSize(format: ImportFormat, bytes: Uint8Array): void {
  const limit = maxBytesFor(format);
  if (bytes.byteLength > limit) {
    const mb = (limit / (1024 * 1024)).toFixed(0);
    throw new ImportError(`Berkas terlalu besar untuk diimpor (batas ${mb} MB untuk format ini).`);
  }
}

function readTextImport(name: string, bytes: Uint8Array, fingerprint: string): ImportDraft {
  if (name.endsWith(".html") || name.endsWith(".htm")) {
    const html = decodeText(bytes);
    if (!html.trim()) throw new ImportError("Berkas HTML kosong.");
    return readHtmlText(html, name, bytes.byteLength, fingerprint);
  }
  if (name.endsWith(".md") || name.endsWith(".markdown")) {
    const text = decodeText(bytes);
    if (!text.trim()) throw new ImportError("Berkas Markdown kosong.");
    return readMarkdownText(text, name, bytes.byteLength, fingerprint);
  }
  const text = decodeText(bytes);
  if (!text.trim()) throw new ImportError("Berkas teks kosong.");
  return readTxtText(text, name, bytes.byteLength, fingerprint);
}

/** Baca satu berkas menjadi draf impor. Melempar [ImportError] bila gagal. */
export async function readImportFile(
  fileName: string,
  bytes: Uint8Array,
  options: ReadImportOptions = {},
): Promise<ImportDraft> {
  const format = formatFromFilename(fileName);
  if (!format) {
    throw new ImportError("Format berkas tidak didukung. Pakai PDF, DOCX, EPUB, HTML, Markdown, TXT, atau gambar PNG/JPG/WebP.");
  }
  if (bytes.byteLength === 0) throw new ImportError("Berkas kosong (0 byte).");
  checkSize(format, bytes);
  const fingerprint = options.fingerprint ?? (await fingerprintBytes(bytes));
  const lower = baseName(fileName).toLowerCase();
  if (format === "txt" || format === "markdown" || format === "html") {
    return readTextImport(lower, bytes, fingerprint);
  }
  if (format === "docx") return readDocxBytes(bytes, fileName, fingerprint);
  if (format === "epub") return readEpubBytes(bytes, fileName, fingerprint);
  if (format === "pdf") {
    return readPdfBytes(bytes, fileName, { fingerprint, onProgress: options.onProgress });
  }
  if (format === "image") {
    return readImageBytes(bytes, fileName, fingerprint, {
      language: options.language,
      signal: options.signal,
      onProgress: options.onProgress,
      recognize: options.recognize,
    });
  }
  throw new ImportError("Format berkas belum didukung.");
}

export { IMPORT_LIMITS, ImportError } from "./types";
export { fingerprintBytes, formatFromFilename, makeDraft, titleFromFilename } from "./plain";
export { readImageList, buildOcrDraft, type OcrLanguage } from "./ocr";
