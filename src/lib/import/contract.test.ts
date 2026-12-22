import { describe, expect, it } from "vitest";
import { IMPORT_LIMITS, ImportError } from "./types";
import {
  cleanBookTitle,
  formatFromFilename,
  makeDraft,
  maxBytesFor,
  normalizeChapter,
  titleFromFilename,
} from "./plain";
import type { StyleSpan } from "../types";

const spans = (value: StyleSpan[]) => value;

describe("kontrak impor: format dan ukuran", () => {
  it("mengenali 7 format dari ekstensi, tanpa peduli huruf besar", () => {
    expect(formatFromFilename("buku.pdf")).toBe("pdf");
    expect(formatFromFilename("Buku.DOCX")).toBe("docx");
    expect(formatFromFilename("buku.epub")).toBe("epub");
    expect(formatFromFilename("buku.html")).toBe("html");
    expect(formatFromFilename("buku.htm")).toBe("html");
    expect(formatFromFilename("buku.md")).toBe("markdown");
    expect(formatFromFilename("buku.markdown")).toBe("markdown");
    expect(formatFromFilename("buku.txt")).toBe("txt");
    expect(formatFromFilename("foto.png")).toBe("image");
    expect(formatFromFilename("foto.JPG")).toBe("image");
    expect(formatFromFilename("foto.jpeg")).toBe("image");
    expect(formatFromFilename("foto.webp")).toBe("image");
  });

  it("menolak ekstensi tak dikenal dan nama tanpa ekstensi", () => {
    expect(formatFromFilename("buku.mobi")).toBeNull();
    expect(formatFromFilename("buku")).toBeNull();
    expect(formatFromFilename("")).toBeNull();
  });

  it("mengambil nama berkas saja dari path dan tidak memakai folder", () => {
    expect(formatFromFilename("/sdcard/Download/buku.pdf")).toBe("pdf");
    expect(formatFromFilename("C:\\Buku\\catatan.md")).toBe("markdown");
  });

  it("batas ukuran: teks lebih kecil dari paket, gambar di tengah", () => {
    expect(maxBytesFor("txt")).toBe(IMPORT_LIMITS.textBytes);
    expect(maxBytesFor("markdown")).toBe(IMPORT_LIMITS.textBytes);
    expect(maxBytesFor("html")).toBe(IMPORT_LIMITS.textBytes);
    expect(maxBytesFor("pdf")).toBe(IMPORT_LIMITS.packageBytes);
    expect(maxBytesFor("docx")).toBe(IMPORT_LIMITS.packageBytes);
    expect(maxBytesFor("epub")).toBe(IMPORT_LIMITS.packageBytes);
    expect(maxBytesFor("image")).toBe(IMPORT_LIMITS.imageBytes);
  });
});

describe("kontrak impor: judul", () => {
  it("membuat judul dari nama berkas tanpa ekstensi dan garis bawah", () => {
    expect(titleFromFilename("catatan_harian_penulis.md")).toBe("catatan harian penulis");
    expect(titleFromFilename("/unduhan/Silat 2026.epub")).toBe("Silat 2026");
    expect(titleFromFilename("tanpa-ekstensi")).toBe("tanpa-ekstensi");
  });

  it("nama berkas kosong atau aneh jatuh ke judul bawaan", () => {
    expect(titleFromFilename("___")).toBe("Tanpa judul");
    expect(titleFromFilename("")).toBe("Tanpa judul");
    expect(cleanBookTitle("   ", "Cadangan")).toBe("Cadangan");
  });

  it("judul dipotong ke batas karakter dan spasi dirapikan", () => {
    const long = "a".repeat(IMPORT_LIMITS.titleChars + 40);
    expect(cleanBookTitle(long)).toHaveLength(IMPORT_LIMITS.titleChars);
    expect(cleanBookTitle("  Naskah   Baru  ")).toBe("Naskah Baru");
  });
});

describe("kontrak impor: normalisasi bab", () => {
  it("judul bab kosong menjadi nomor urut", () => {
    expect(normalizeChapter({ title: "  ", body: "isi", spans: [] }, 2).title).toBe("Bab 3");
  });

  it("rentang gaya di luar panjang teks dipotong dan dirapikan", () => {
    const chapter = normalizeChapter(
      {
        title: "Bab satu",
        body: "Halo dunia",
        spans: spans([
          { start: 0, end: 4, style: "BOLD" },
          { start: 5, end: 999, style: "ITALIC" },
          { start: 50, end: 60, style: "BOLD" },
        ]),
      },
      0,
    );
    expect(chapter.spans).toEqual([
      { start: 0, end: 4, style: "BOLD" },
      { start: 5, end: 10, style: "ITALIC" },
    ]);
  });

  it("makeDraft menerima bab bergaya dan mengisi metadata yang hilang", () => {
    const draft = makeDraft({
      format: "markdown",
      title: "",
      author: "  Putra  ",
      fileName: "/tmp/naskah satu.md",
      fileBytes: 12,
      fingerprint: "abc",
      chapters: [{ title: "# Bab", body: "**tebal**", spans: spans([{ start: 0, end: 5, style: "BOLD" }]) }],
    });
    expect(draft.title).toBe("naskah satu");
    expect(draft.author).toBe("Putra");
    expect(draft.fileName).toBe("naskah satu.md");
    expect(draft.chapters[0].spans).toEqual([{ start: 0, end: 5, style: "BOLD" }]);
  });

  it("menolak naskah kosong tanpa teks", () => {
    expect(() =>
      makeDraft({
        format: "txt",
        title: "Kosong",
        author: "",
        fileName: "kosong.txt",
        fileBytes: 0,
        chapters: [],
      }),
    ).toThrow(ImportError);
    expect(() =>
      makeDraft({
        format: "txt",
        title: "Kosong",
        author: "",
        fileName: "kosong.txt",
        fileBytes: 3,
        chapters: [{ title: "Bab", body: "   \n  ", spans: [] }],
      }),
    ).toThrow("Berkas kosong");
  });

  it("menolak teks di atas batas karakter", () => {
    const huge = "x".repeat(IMPORT_LIMITS.textChars + 1);
    expect(() =>
      makeDraft({
        format: "txt",
        title: "Besar",
        author: "",
        fileName: "besar.txt",
        fileBytes: huge.length,
        chapters: [{ title: "Bab", body: huge, spans: [] }],
      }),
    ).toThrow("terlalu panjang");
  });
});
