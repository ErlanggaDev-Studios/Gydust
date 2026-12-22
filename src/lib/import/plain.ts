/**
 * Bagian bersama impor web: deteksi format dari nama/isi berkas, batas ukuran,
 * pembersihan judul, dan normalisasi bab ke model internal.
 */

import { normalizeSpansForText } from "../richtext";
import { IMPORT_LIMITS, ImportError, type ImportChapter, type ImportDraft, type ImportFormat } from "./types";

const EXTENSION_FORMATS: Record<string, ImportFormat> = {
  pdf: "pdf",
  docx: "docx",
  epub: "epub",
  html: "html",
  htm: "html",
  md: "markdown",
  markdown: "markdown",
  txt: "txt",
  png: "image",
  jpg: "image",
  jpeg: "image",
  webp: "image",
};

/** Nama berkas saja, tanpa folder, aman ditampilkan. */
export function baseName(fileName: string): string {
  return (fileName.split(/[\\/]/).pop() ?? "").trim();
}

export function formatFromFilename(fileName: string): ImportFormat | null {
  const name = baseName(fileName);
  const dot = name.lastIndexOf(".");
  if (dot < 0) return null;
  return EXTENSION_FORMATS[name.slice(dot + 1).toLowerCase()] ?? null;
}

export function maxBytesFor(format: ImportFormat): number {
  if (format === "txt" || format === "markdown" || format === "html") return IMPORT_LIMITS.textBytes;
  if (format === "image") return IMPORT_LIMITS.imageBytes;
  return IMPORT_LIMITS.packageBytes;
}

/** Judul buku usulan dari nama berkas, tanpa ekstensi dan tanpa garis bawah. */
export function titleFromFilename(fileName: string): string {
  const base = baseName(fileName).replace(/\.[^.]+$/, "");
  return cleanBookTitle(base.replace(/_+/g, " "));
}

function squash(value: string): string {
  return value.replace(/\s+/g, " ").trim();
}

export function cleanBookTitle(value: string, fallback = "Tanpa judul"): string {
  const clean = squash(value).slice(0, IMPORT_LIMITS.titleChars).trim();
  return clean || fallback;
}

export function cleanChapterTitle(value: string, fallback: string): string {
  const clean = squash(value).slice(0, IMPORT_LIMITS.chapterTitleChars).trim();
  return clean || fallback;
}

/** Normalisasi satu bab: judul aman dan rentang gaya dipotong ke panjang teks. */
export function normalizeChapter(chapter: ImportChapter, index: number): ImportChapter {
  return {
    title: cleanChapterTitle(chapter.title, `Bab ${index + 1}`),
    body: chapter.body,
    spans: normalizeSpansForText(chapter.spans, chapter.body),
  };
}

export function normalizeChapters(chapters: ImportChapter[]): ImportChapter[] {
  return chapters.map(normalizeChapter);
}

export function totalChars(chapters: ImportChapter[]): number {
  return chapters.reduce((sum, chapter) => sum + chapter.body.length, 0);
}

export function assertHasContent(chapters: ImportChapter[]): void {
  if (chapters.length === 0 || !chapters.some((chapter) => chapter.body.trim().length > 0)) {
    throw new ImportError("Berkas kosong — tidak ada teks yang bisa diimpor.");
  }
}

export function assertTextBudget(chapters: ImportChapter[]): void {
  const total = totalChars(chapters);
  if (total > IMPORT_LIMITS.textChars) {
    throw new ImportError(
      `Teks hasil impor terlalu panjang (${total.toLocaleString("id-ID")} karakter, batas ${IMPORT_LIMITS.textChars.toLocaleString("id-ID")}).`,
    );
  }
}

export interface DraftInput {
  format: ImportFormat;
  title: string;
  author: string;
  chapters: ImportChapter[];
  fileName: string;
  fileBytes: number;
  fingerprint?: string;
  coverImage?: string;
  coverSource?: string;
  warnings?: string[];
}

/** Susun draf impor siap pratinjau; menolak naskah kosong atau di atas batas. */
export function makeDraft(input: DraftInput): ImportDraft {
  const chapters = normalizeChapters(input.chapters);
  assertHasContent(chapters);
  assertTextBudget(chapters);
  return {
    format: input.format,
    title: cleanBookTitle(input.title, titleFromFilename(input.fileName)),
    author: squash(input.author),
    chapters,
    coverImage: input.coverImage,
    coverSource: input.coverSource,
    warnings: input.warnings ?? [],
    fingerprint: input.fingerprint ?? "",
    fileName: baseName(input.fileName),
    fileBytes: input.fileBytes,
  };
}

/** SHA-256 heksadesimal dari isi berkas, untuk mencegah impor ganda. */
export async function fingerprintBytes(bytes: Uint8Array): Promise<string> {
  if (typeof crypto !== "undefined" && crypto.subtle) {
    const copy = new Uint8Array(bytes);
    const digest = await crypto.subtle.digest("SHA-256", copy);
    return Array.from(new Uint8Array(digest))
      .map((byte) => byte.toString(16).padStart(2, "0"))
      .join("");
  }
  // Cadangan tanpa SubtleCrypto (halaman bukan HTTPS): sidik isi sederhana.
  let hash = 2166136261;
  for (let i = 0; i < bytes.length; i += 1) {
    hash ^= bytes[i];
    hash = Math.imul(hash, 16777619);
  }
  return `fnv-${(hash >>> 0).toString(16)}-${bytes.length}`;
}
