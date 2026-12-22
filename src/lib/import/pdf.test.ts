// @vitest-environment node
import { describe, expect, it } from "vitest";
import { GlobalWorkerOptions } from "pdfjs-dist/legacy/build/pdf.mjs";
import { pdfItemsToLines, buildPdfDraft } from "./pdf";
import { readImportFile } from "./index";
import { ImportError } from "./types";

GlobalWorkerOptions.workerSrc = new URL(
  "../../../node_modules/pdfjs-dist/legacy/build/pdf.worker.min.mjs",
  import.meta.url,
).href;

function makePdf(lines: string[], info?: { title: string; author: string }): Uint8Array {
  const escaped = (text: string) => text.replace(/\\/g, "\\\\").replace(/\(/g, "\\(").replace(/\)/g, "\\)");
  const content = lines.map((line, index) => `BT /F1 12 Tf 72 ${720 - index * 20} Td (${escaped(line)}) Tj ET`).join("\n");
  const objs: string[] = [
    "<< /Type /Catalog /Pages 2 0 R >>",
    "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
    "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    `<< /Length ${content.length} >>\nstream\n${content}\nendstream`,
  ];
  if (info) {
    objs.push(`<< /Title (${escaped(info.title)}) /Author (${escaped(info.author)}) >>`);
  }
  let out = "%PDF-1.4\n";
  const offsets: number[] = [];
  objs.forEach((body, index) => {
    offsets.push(out.length);
    out += `${index + 1} 0 obj\n${body}\nendobj\n`;
  });
  const xref = out.length;
  out += `xref\n0 ${objs.length + 1}\n0000000000 65535 f \n`;
  for (const offset of offsets) out += `${String(offset).padStart(10, "0")} 00000 n \n`;
  const infoRef = info ? ` /Info ${objs.length} 0 R` : "";
  out += `trailer\n<< /Size ${objs.length + 1} /Root 1 0 R${infoRef} >>\nstartxref\n${xref}\n%%EOF`;
  return new TextEncoder().encode(out);
}

describe("pdf.js: susun baris dari potongan teks", () => {
  it("menggabungkan potongan sebaris dan memberi spasi pada celah", () => {
    const lines = pdfItemsToLines([
      { str: "Halo", transform: [1, 0, 0, 12, 72, 700], width: 26 },
      { str: "dunia", transform: [1, 0, 0, 12, 110, 700], width: 30 },
      { str: "Baris dua", transform: [1, 0, 0, 12, 72, 670], width: 50 },
    ]);
    expect(lines).toEqual(["Halo dunia", "Baris dua"]);
  });
});

describe("impor PDF", () => {
  it("membaca teks, metadata, dan memecah bab dari penanda BAB", async () => {
    const bytes = makePdf(
      ["BAB 1", "Halo dunia", "Baris kedua", "BAB 2", "Isi bab dua"],
      { title: "Buku PDF", author: "Penulis PDF" },
    );
    const draft = await readImportFile("abaikan.pdf", bytes);
    expect(draft.format).toBe("pdf");
    expect(draft.title).toBe("Buku PDF");
    expect(draft.author).toBe("Penulis PDF");
    expect(draft.chapters.map((chapter) => chapter.title)).toEqual(["BAB 1", "BAB 2"]);
    expect(draft.chapters[0].body).toContain("Halo dunia");
    expect(draft.chapters[0].body).toContain("Baris kedua");
    expect(draft.chapters[1].body).toContain("Isi bab dua");
  });

  it("menolak PDF tanpa lapisan teks (pindaian)", async () => {
    const blank = makePdf([]);
    await expect(readImportFile("pindaian.pdf", blank)).rejects.toThrow("lapisan teks");
  });

  it("menolak berkas PDF rusak", async () => {
    await expect(readImportFile("rusak.pdf", new TextEncoder().encode("bukan pdf"))).rejects.toThrow(ImportError);
  });

  it("buildPdfDraft tanpa penanda bab menjadi satu bab", () => {
    const draft = buildPdfDraft({
      pages: ["Baris satu\nBaris dua"],
      title: "Catatan",
      author: "",
      fileName: "catatan.pdf",
      fileBytes: 10,
      fingerprint: "f",
    });
    expect(draft.chapters).toHaveLength(1);
    expect(draft.chapters[0].title).toBe("Catatan");
    expect(draft.chapters[0].body).toBe("Baris satu\nBaris dua");
  });
});
