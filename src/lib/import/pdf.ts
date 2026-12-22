/**
 * Pembaca PDF web dengan pdf.js (Apache-2.0). Hanya PDF berlapis teks yang
 * didukung: halaman diurai menjadi baris teks, bab dipecah dari baris berpola
 * "BAB 1"/"Chapter 1"/"Prolog"/"Epilog", dan halaman pertama dirender menjadi
 * sampul JPEG bila peramban mendukung kanvas. PDF pindai dan PDF berkata sandi
 * ditolak dengan pesan jelas.
 */

import { getDocument, GlobalWorkerOptions } from "pdfjs-dist/legacy/build/pdf.mjs";
import workerSource from "pdfjs-dist/legacy/build/pdf.worker.min.mjs?raw";
import { makeDraft, titleFromFilename } from "./plain";
import { chaptersFromLines, plainLine, type ImportLine } from "./lines";
import { looksLikeHeading } from "./text";
import { ImportError, type ImportDraft } from "./types";

let workerReady = false;

function ensurePdfWorker(): void {
  if (workerReady || typeof Worker === "undefined") return;
  const blob = new Blob([workerSource], { type: "text/javascript" });
  GlobalWorkerOptions.workerSrc = URL.createObjectURL(blob);
  workerReady = true;
}

interface PdfTextItem {
  str?: unknown;
  transform?: number[];
  width?: number;
}

function cleanMeta(value: unknown): string {
  if (typeof value !== "string") return "";
  return value
    .replace(/^Microsoft (Word|PowerPoint) - /i, "")
    .replace(/\.(docx?|rtf|odt)$/i, "")
    .replace(/\s+/g, " ")
    .trim();
}

/** Susun baris-baris satu halaman dari potongan teks pdf.js berdasarkan posisi. */
export function pdfItemsToLines(items: PdfTextItem[]): string[] {
  const pieces: Array<{ text: string; x: number; y: number; width: number; size: number }> = [];
  for (const item of items) {
    if (typeof item.str !== "string" || !item.str.trim()) continue;
    const transform = item.transform ?? [1, 0, 0, 10, 0, 0];
    pieces.push({
      text: item.str.replace(/\s+/g, " "),
      x: Number(transform[4]) || 0,
      y: Number(transform[5]) || 0,
      width: Number(item.width) || 0,
      size: Math.max(1, Math.abs(Number(transform[3])) || Math.abs(Number(transform[0])) || 10),
    });
  }
  const lines: Array<{ y: number; size: number; pieces: typeof pieces }> = [];
  for (const piece of pieces) {
    const line = lines.find((candidate) => Math.abs(candidate.y - piece.y) <= Math.max(2, piece.size * 0.35));
    if (line) {
      line.pieces.push(piece);
      line.y = (line.y + piece.y) / 2;
      line.size = Math.max(line.size, piece.size);
    } else {
      lines.push({ y: piece.y, size: piece.size, pieces: [piece] });
    }
  }
  lines.sort((a, b) => b.y - a.y);
  return lines
    .map((line) => {
      const sorted = [...line.pieces].sort((a, b) => a.x - b.x);
      let text = "";
      let endX = -Infinity;
      for (const piece of sorted) {
        if (text && piece.x - endX > line.size * 0.2 && !/\s$/.test(text) && !/^\s/.test(piece.text)) {
          text += " ";
        }
        text += piece.text;
        endX = piece.x + piece.width;
      }
      return text.replace(/\s+/g, " ").trim();
    })
    .filter((line) => line.length > 0);
}

async function renderPdfCover(
  doc: Awaited<ReturnType<typeof getDocument>["promise"]>,
): Promise<string | undefined> {
  try {
    if (typeof document === "undefined") return undefined;
    const page = await doc.getPage(1);
    const base = page.getViewport({ scale: 1 });
    if (!base.width || !base.height) return undefined;
    const scale = Math.min(2, 600 / base.width);
    const viewport = page.getViewport({ scale });
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.ceil(viewport.width));
    canvas.height = Math.max(1, Math.ceil(viewport.height));
    const context = canvas.getContext("2d");
    if (!context) return undefined;
    await page.render({ canvas, viewport }).promise;
    return canvas.toDataURL("image/jpeg", 0.82);
  } catch {
    // Sampul opsional: PDF tetap diimpor walau halaman pertama gagal dirender.
    return undefined;
  }
}

export interface PdfReadOptions {
  fingerprint: string;
  onProgress?: (page: number, total: number) => void;
}

export async function readPdfBytes(
  bytes: Uint8Array,
  fileName: string,
  options: PdfReadOptions,
): Promise<ImportDraft> {
  ensurePdfWorker();
  const loadingTask = getDocument({
    data: new Uint8Array(bytes),
    disableFontFace: true,
    useSystemFonts: false,
  });
  let pages: string[] = [];
  let metaTitle = "";
  let metaAuthor = "";
  let coverImage: string | undefined;
  try {
    const doc = await loadingTask.promise;
    if (doc.numPages === 0) throw new ImportError("PDF tidak memiliki halaman.");
    try {
      const metadata = await doc.getMetadata().catch(() => null);
      const info = (metadata?.info ?? {}) as Record<string, unknown>;
      metaTitle = cleanMeta(info.Title);
      metaAuthor = cleanMeta(info.Author);
    } catch {
      // Metadata opsional.
    }
    try {
      coverImage = await renderPdfCover(doc);
    } catch {
      coverImage = undefined;
    }
    for (let number = 1; number <= doc.numPages; number += 1) {
      const page = await doc.getPage(number);
      const content = await page.getTextContent();
      pages.push(pdfItemsToLines(content.items as PdfTextItem[]).join("\n"));
      options.onProgress?.(number, doc.numPages);
    }
  } catch (error) {
    if (error instanceof ImportError) throw error;
    const name = (error as { name?: string } | null)?.name ?? "";
    if (name === "PasswordException") {
      throw new ImportError("PDF berkata sandi atau terenkripsi tidak didukung.");
    }
    throw new ImportError("PDF rusak atau tidak bisa dibaca.");
  } finally {
    await loadingTask.destroy().catch(() => undefined);
  }
  if (!pages.some((page) => page.trim())) {
    throw new ImportError(
      "PDF tidak memiliki lapisan teks (kemungkinan hasil pindai). Impor sebagai gambar untuk OCR.",
    );
  }
  const title = metaTitle || titleFromFilename(fileName);
  return buildPdfDraft({
    pages,
    title,
    author: metaAuthor,
    fileName,
    fileBytes: bytes.byteLength,
    fingerprint: options.fingerprint,
    coverImage,
  });
}

/** Susun draf impor dari teks per halaman PDF (dipakai juga oleh test). */
export function buildPdfDraft(input: {
  pages: string[];
  title: string;
  author: string;
  fileName: string;
  fileBytes: number;
  fingerprint: string;
  coverImage?: string;
}): ImportDraft {
  const fallbackTitle = titleFromFilename(input.fileName);
  const sections: Array<{ title: string; lines: string[] }> = [];
  let current: { title: string; lines: string[] } | null = null;
  for (const page of input.pages) {
    for (const raw of page.split("\n")) {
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
    title: section.title || (filled.length === 1 ? input.title : `Bab ${index + 1}`),
    lines: section.lines.map((line): ImportLine => plainLine(line)),
  }));
  return makeDraft({
    format: "pdf",
    title: input.title || fallbackTitle,
    author: input.author,
    chapters: chaptersFromLines(rawChapters),
    fileName: input.fileName,
    fileBytes: input.fileBytes,
    fingerprint: input.fingerprint,
    coverImage: input.coverImage,
    coverSource: input.coverImage,
    warnings: ["PDF hanya mengimpor teks dan paragraf; gambar, grafik, dan tata letak kolom tidak dipertahankan."],
  });
}
