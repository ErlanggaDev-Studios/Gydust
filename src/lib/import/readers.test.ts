// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import sampleTxt from "./__fixtures__/sample.txt?raw";
import sampleMd from "./__fixtures__/sample.md?raw";
import sampleHtml from "./__fixtures__/sample.html?raw";
import { readImportFile } from "./index";
import { ImportError } from "./types";
import { decodeText } from "./text";

const enc = (text: string) => new TextEncoder().encode(text);
const fixture = (name: string) =>
  enc(name === "sample.txt" ? sampleTxt : name === "sample.md" ? sampleMd : sampleHtml);

function styleAt(body: string, spans: { start: number; end: number; style: string }[], style: string, word: string) {
  const start = body.indexOf(word);
  const end = start + word.length;
  return spans.some((span) => span.style === style && span.start <= start && span.end >= end);
}

describe("impor TXT", () => {
  it("memecah bab dari penanda BAB dan menjaga paragraf", async () => {
    const draft = await readImportFile("catatan_harian.txt", fixture("sample.txt"));
    expect(draft.format).toBe("txt");
    expect(draft.title).toBe("catatan harian");
    expect(draft.chapters.map((chapter) => chapter.title)).toEqual(["BAB 1", "BAB 2"]);
    expect(draft.chapters[0].body).toContain("Matahari sudah tinggi");
    expect(draft.chapters[1].body).toContain("Hujan turun sejak sore.");
    expect(draft.chapters[0].spans).toEqual([]);
  });

  it("satu bab saja bila tidak ada penanda bab", async () => {
    const draft = await readImportFile("puisi.txt", enc("Baris satu.\nBaris dua."));
    expect(draft.chapters).toHaveLength(1);
    expect(draft.chapters[0].title).toBe("puisi");
    expect(draft.chapters[0].body).toBe("Baris satu.\nBaris dua.");
    expect(draft.warnings.length).toBeGreaterThan(0);
  });

  it("membaca UTF-8 dengan BOM dan Windows-1252 tanpa membuang isi", () => {
    const bom = new Uint8Array([0xef, 0xbb, 0xbf, ...enc("Halo")]);
    expect(decodeText(bom)).toBe("Halo");
    // 0xe9 = é dalam Windows-1252, bukan UTF-8 yang sah.
    expect(decodeText(new Uint8Array([0x63, 0x61, 0x66, 0xe9]))).toBe("café");
  });

  it("menolak berkas kosong dan terlalu besar", async () => {
    await expect(readImportFile("kosong.txt", new Uint8Array())).rejects.toThrow(ImportError);
    await expect(readImportFile("spasi.txt", enc("  \n\n "))).rejects.toThrow("kosong");
    const big = new Uint8Array(10 * 1024 * 1024 + 1).fill(65);
    await expect(readImportFile("besar.txt", big)).rejects.toThrow("terlalu besar");
  });
});

describe("impor Markdown", () => {
  it("mengambil front matter, bab dari heading, dan gaya sebaris", async () => {
    const draft = await readImportFile("abaikan.md", fixture("sample.md"));
    expect(draft.format).toBe("markdown");
    expect(draft.title).toBe("Catatan Perjalanan");
    expect(draft.author).toBe("Putra");
    expect(draft.chapters.map((chapter) => chapter.title)).toEqual(["Pelabuhan"]);
    const first = draft.chapters[0];
    expect(first.body).not.toContain("**");
    expect(first.body).toContain("Pagi itu cerah sekali.");
    expect(styleAt(first.body, first.spans, "BOLD", "cerah")).toBe(true);
    expect(styleAt(first.body, first.spans, "ITALIC", "lembut")).toBe(true);
    expect(styleAt(first.body, first.spans, "QUOTE", "Laut selalu")).toBe(true);
    expect(styleAt(first.body, first.spans, "BULLET", "Tiket")).toBe(true);
    expect(first.body).toContain("* * *");
    expect(styleAt(first.body, first.spans, "HEADING", "Malam")).toBe(true);
    expect(styleAt(first.body, first.spans, "CODE", "kapal")).toBe(true);
  });

  it("Markdown tanpa heading menjadi satu bab dengan gaya tetap", async () => {
    const draft = await readImportFile("naskah.md", enc("Teks **tebal** dan *miring*."));
    expect(draft.chapters).toHaveLength(1);
    expect(draft.title).toBe("naskah");
    expect(draft.chapters[0].body).toBe("Teks tebal dan miring.");
    expect(styleAt(draft.chapters[0].body, draft.chapters[0].spans, "BOLD", "tebal")).toBe(true);
    expect(styleAt(draft.chapters[0].body, draft.chapters[0].spans, "ITALIC", "miring")).toBe(true);
  });
});

describe("impor HTML", () => {
  it("mengambil judul, penulis, bab, dan gaya tanpa script", async () => {
    const draft = await readImportFile("buku.html", fixture("sample.html"));
    expect(draft.format).toBe("html");
    expect(draft.title).toBe("Buku HTML");
    expect(draft.author).toBe("Sari");
    expect(draft.chapters.map((chapter) => chapter.title)).toEqual(["Bab Satu", "Bab Dua"]);
    const first = draft.chapters[0];
    expect(first.body).toContain("Halo dunia yang indah.");
    expect(styleAt(first.body, first.spans, "BOLD", "dunia")).toBe(true);
    expect(styleAt(first.body, first.spans, "ITALIC", "indah")).toBe(true);
    expect(styleAt(first.body, first.spans, "QUOTE", "Kutipan pertama.")).toBe(true);
    expect(styleAt(first.body, first.spans, "BULLET", "Butir satu")).toBe(true);
    expect(first.body).toContain("* * *");
    expect(first.body).not.toContain("alert");
    const second = draft.chapters[1];
    expect(styleAt(second.body, second.spans, "CODE", "kode")).toBe(true);
  });

  it("HTML tanpa heading menjadi satu bab", async () => {
    const draft = await readImportFile("catatan.htm", enc("<html><body><p>Satu dua <b>tiga</b>.</p></body></html>"));
    expect(draft.chapters).toHaveLength(1);
    expect(draft.chapters[0].title).toBe("catatan");
    expect(draft.chapters[0].body).toBe("Satu dua tiga.");
    expect(styleAt(draft.chapters[0].body, draft.chapters[0].spans, "BOLD", "tiga")).toBe(true);
  });
});

describe("validasi format", () => {
  it("menolak ekstensi tak dikenal", async () => {
    await expect(readImportFile("buku.mobi", enc("isi"))).rejects.toThrow("tidak didukung");
  });
});
