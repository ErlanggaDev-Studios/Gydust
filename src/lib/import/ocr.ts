/**
 * Impor gambar dengan OCR lokal di peramban memakai Tesseract.js (Apache-2.0)
 * dan data bahasa `ind` + `eng` dari tessdata_fast yang dibundel di `public/ocr/`.
 * Tidak ada gambar atau teks yang dikirim ke server: worker, inti WASM, dan data
 * bahasa dimuat dari berkas aplikasi sendiri.
 */

import { makeDraft, titleFromFilename, fingerprintBytes } from "./plain";
import { chaptersFromLines, plainLine, type ImportLine } from "./lines";
import { looksLikeHeading } from "./text";
import { ImportError, type ImportDraft } from "./types";

export type OcrLanguage = "ind+eng" | "ind" | "eng";

export type OcrRecognizer = (
  image: Uint8Array,
  language: OcrLanguage,
  onProgress: (progress: number, status: string) => void,
  signal?: AbortSignal,
) => Promise<string>;

export interface OcrOptions {
  language?: OcrLanguage;
  signal?: AbortSignal;
  onProgress?: (done: number, total: number) => void;
  /** Untuk test: ganti mesin OCR dengan fungsi tiruan. */
  recognize?: OcrRecognizer;
}

function assertImageBytes(bytes: Uint8Array): void {
  const png = bytes.length >= 8 && bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47;
  const jpeg = bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
  const webp =
    bytes.length >= 12 &&
    bytes[0] === 0x52 && bytes[1] === 0x49 && bytes[2] === 0x46 && bytes[3] === 0x46 &&
    bytes[8] === 0x57 && bytes[9] === 0x45 && bytes[10] === 0x42 && bytes[11] === 0x50;
  if (!png && !jpeg && !webp) {
    throw new ImportError("Berkas gambar rusak atau bukan PNG/JPG/WebP.");
  }
}

async function recognizeWithTesseract(
  image: Uint8Array,
  language: OcrLanguage,
  onProgress: (progress: number, status: string) => void,
  signal?: AbortSignal,
): Promise<string> {
  if (signal?.aborted) throw new ImportError("Impor dibatalkan.");
  const { createWorker } = await import("tesseract.js");
  const base = new URL("./ocr/", window.location.href).href;
  let worker: Awaited<ReturnType<typeof createWorker>> | null = null;
  const abort = () => {
    if (worker) void worker.terminate().catch(() => undefined);
  };
  signal?.addEventListener("abort", abort, { once: true });
  try {
    worker = await createWorker(language, 1, {
      workerPath: `${base}worker.min.js`,
      corePath: `${base}tesseract-core-simd-lstm.wasm.js`,
      langPath: base.replace(/\/$/, ""),
      gzip: false,
      workerBlobURL: false,
      logger: (message: { progress?: number; status?: string }) => {
        if (typeof message.progress === "number") onProgress(message.progress, message.status ?? "");
      },
    });
    if (signal?.aborted) throw new ImportError("Impor dibatalkan.");
    const result = await worker.recognize(new Uint8Array(image));
    if (signal?.aborted) throw new ImportError("Impor dibatalkan.");
    return result.data.text ?? "";
  } catch (error) {
    if (error instanceof ImportError) throw error;
    if (signal?.aborted) throw new ImportError("Impor dibatalkan.");
    throw new ImportError("OCR gagal dijalankan. Periksa koneksi berkas aplikasi atau coba gambar lain.");
  } finally {
    signal?.removeEventListener("abort", abort);
    if (worker) await worker.terminate().catch(() => undefined);
  }
}

/** Pecah teks hasil OCR per gambar menjadi bab berdasarkan penanda bab. */
export function buildOcrDraft(input: {
  pages: string[];
  title: string;
  fileName: string;
  fileBytes: number;
  fingerprint: string;
}): ImportDraft {
  if (!input.pages.some((page) => page.trim())) {
    throw new ImportError("Teks tidak ditemukan pada gambar. Coba gambar yang lebih jelas atau lebih dekat.");
  }
  const fallbackTitle = titleFromFilename(input.fileName);
  const bookTitle = input.title.trim() || fallbackTitle || "Hasil OCR";
  const sections: Array<{ title: string; lines: string[] }> = [];
  let current: { title: string; lines: string[] } | null = null;
  for (const page of input.pages) {
    for (const raw of page.replace(/\r\n?/g, "\n").split("\n")) {
      const line = raw.replace(/\s+$/, "");
      if (!line.trim()) continue;
      const heading = looksLikeHeading(line);
      if (heading) {
        if (current) sections.push(current);
        current = { title: heading, lines: [] };
        continue;
      }
      if (!current) current = { title: "", lines: [] };
      current.lines.push(line);
    }
  }
  if (current) sections.push(current);
  const filled = sections.filter((section) => section.lines.length > 0 || section.title);
  const rawChapters = filled.map((section, index) => ({
    title: section.title || (filled.length === 1 ? bookTitle : `Bab ${index + 1}`),
    lines: section.lines.map((line): ImportLine => plainLine(line.trim())),
  }));
  return makeDraft({
    format: "image",
    title: bookTitle,
    author: "",
    chapters: chaptersFromLines(rawChapters),
    fileName: input.fileName,
    fileBytes: input.fileBytes,
    fingerprint: input.fingerprint,
    warnings: [
      "Teks dibaca dengan OCR lokal. Periksa ejaan; tulisan tangan, aksara non-Latin, dan gambar buram tidak dikenali.",
    ],
  });
}

function joinTexts(pages: string[]): string {
  return pages.join("\n").replace(/\n{3,}/g, "\n\n");
}

/** Baca satu gambar menjadi draf impor. Hanya teks polos tanpa gaya. */
export async function readImageBytes(
  bytes: Uint8Array,
  fileName: string,
  fingerprint: string,
  options: OcrOptions = {},
): Promise<ImportDraft> {
  assertImageBytes(bytes);
  const recognize = options.recognize ?? recognizeWithTesseract;
  const language = options.language ?? "ind+eng";
  const text = await recognize(bytes, language, () => undefined, options.signal);
  if (options.signal?.aborted) throw new ImportError("Impor dibatalkan.");
  options.onProgress?.(1, 1);
  return buildOcrDraft({
    pages: [text],
    title: titleFromFilename(fileName),
    fileName,
    fileBytes: bytes.byteLength,
    fingerprint,
  });
}

/** Baca beberapa gambar (maks. 30) sebagai satu buku; tiap gambar jadi halaman OCR. */
export async function readImageList(
  files: Array<{ name: string; bytes: Uint8Array }>,
  options: OcrOptions = {},
): Promise<ImportDraft> {
  if (files.length === 0) throw new ImportError("Tidak ada gambar yang dipilih.");
  if (files.length > 30) {
    throw new ImportError("Terlalu banyak gambar (maksimal 30 gambar per impor).");
  }
  const recognize = options.recognize ?? recognizeWithTesseract;
  const language = options.language ?? "ind+eng";
  const pages: string[] = [];
  let totalBytes = 0;
  for (let index = 0; index < files.length; index += 1) {
    const file = files[index];
    if (options.signal?.aborted) throw new ImportError("Impor dibatalkan.");
    assertImageBytes(file.bytes);
    totalBytes += file.bytes.byteLength;
    const text = await recognize(
      file.bytes,
      language,
      (progress) => {
        const overall = (index + Math.max(0, Math.min(1, progress))) / files.length;
        options.onProgress?.(overall, 1);
      },
      options.signal,
    );
    pages.push(text);
    options.onProgress?.(index + 1, files.length);
  }
  const hashes: string[] = [];
  for (const file of files) hashes.push(await fingerprintBytes(file.bytes));
  const fingerprint = await fingerprintBytes(new TextEncoder().encode(hashes.join("-")));
  return buildOcrDraft({
    pages,
    title: titleFromFilename(files[0].name),
    fileName: files[0].name,
    fileBytes: totalBytes,
    fingerprint: `${fingerprint}:${joinTexts(pages).length}`,
  });
}
