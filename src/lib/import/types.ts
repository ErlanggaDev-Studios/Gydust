/**
 * Kontrak impor buku/naskah Libratamentum (tahap 0).
 *
 * Semua pembaca format (TXT, Markdown, HTML, DOCX, EPUB, PDF, gambar) menghasilkan
 * [ImportDraft] yang sama. Isi bab memakai teks murni + [StyleSpan], jadi buku
 * hasil impor adalah buku biasa yang bisa disunting, disinkronkan, dan diekspor.
 */

import type { StyleSpan } from "../types";

export type ImportFormat = "pdf" | "docx" | "epub" | "html" | "markdown" | "txt" | "image";

export const IMPORT_FORMATS: ImportFormat[] = [
  "pdf",
  "docx",
  "epub",
  "html",
  "markdown",
  "txt",
  "image",
];

/** Batas ukuran dan jumlah yang sama dengan versi Android (`ImportLimits`). */
export const IMPORT_LIMITS = {
  textBytes: 10 * 1024 * 1024,
  packageBytes: 50 * 1024 * 1024,
  imageBytes: 20 * 1024 * 1024,
  ocrPages: 30,
  zipEntries: 5_000,
  zipUncompressedBytes: 200 * 1024 * 1024,
  textChars: 5_000_000,
  titleChars: 120,
  chapterTitleChars: 160,
} as const;

export interface ImportChapter {
  title: string;
  body: string;
  spans: StyleSpan[];
}

export interface ImportDraft {
  format: ImportFormat;
  title: string;
  author: string;
  chapters: ImportChapter[];
  /** Sampul hasil ekstraksi berupa data URL JPEG; kosong berarti sampul warna. */
  coverImage?: string;
  coverSource?: string;
  warnings: string[];
  /** SHA-256 isi berkas, dipakai mencegah impor ganda. */
  fingerprint: string;
  fileName: string;
  fileBytes: number;
}

/** Galat impor dengan pesan yang aman ditampilkan langsung ke pengguna. */
export class ImportError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "ImportError";
  }
}
