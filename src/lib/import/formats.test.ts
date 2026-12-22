// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { createZip } from "../zip";
import { readImportFile } from "./index";
import { ImportError } from "./types";
import type { StyleSpan } from "../types";

const utf8 = (text: string) => new TextEncoder().encode(text);
const xml = (body: string) => `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>${body}`;

function styleAt(body: string, spans: StyleSpan[], style: string, word: string): boolean {
  const start = body.indexOf(word);
  if (start < 0) return false;
  const end = start + word.length;
  return spans.some((span) => span.style === style && span.start <= start && span.end >= end);
}

function zip(entries: Array<{ name: string; data: string | Uint8Array }>): Uint8Array {
  return createZip(entries);
}

function buildDocx(options: { withThumbnail?: boolean; withBody?: boolean } = {}): Uint8Array {
  const styles = xml(
    `<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">` +
      `<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/></w:style>` +
      `<w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/></w:style>` +
      `</w:styles>`,
  );
  const core = xml(
    `<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">` +
      `<dc:title>Buku Dokumen</dc:title><dc:creator>Penulis Word</dc:creator></cp:coreProperties>`,
  );
  const document = xml(
    `<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>` +
      `<w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Bab Satu</w:t></w:r></w:p>` +
      `<w:p><w:r><w:t>Halo </w:t></w:r><w:r><w:rPr><w:b/></w:rPr><w:t>tebal</w:t></w:r>` +
      `<w:r><w:t> dan </w:t></w:r><w:r><w:rPr><w:i/></w:rPr><w:t>miring</w:t></w:r><w:r><w:t>.</w:t></w:r></w:p>` +
      `<w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r><w:t>Butir satu</w:t></w:r></w:p>` +
      `<w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Bab Dua</w:t></w:r></w:p>` +
      `<w:p><w:pPr><w:pStyle w:val="Heading2"/></w:pPr><w:r><w:t>Subjudul</w:t></w:r></w:p>` +
      `<w:p><w:r><w:t>Isi bab dua.</w:t></w:r></w:p>` +
      `</w:body></w:document>`,
  );
  const entries: Array<{ name: string; data: string | Uint8Array }> = [
    { name: "[Content_Types].xml", data: xml(`<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>`) },
    { name: "word/styles.xml", data: styles },
    { name: "docProps/core.xml", data: core },
  ];
  if (options.withBody !== false) entries.push({ name: "word/document.xml", data: document });
  if (options.withThumbnail) entries.push({ name: "docProps/thumbnail.jpeg", data: new Uint8Array([0xff, 0xd8, 0xff, 0xd9]) });
  return zip(entries);
}

function buildEpub(options: { drm?: boolean; singleSpine?: boolean } = {}): Uint8Array {
  const container = xml(
    `<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">` +
      `<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>`,
  );
  const chapters = options.singleSpine
    ? [
        xml(
          `<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Tunggal</title></head><body>` +
            `<h1>Bab A</h1><p>Satu <strong>dua</strong>.</p><h1>Bab B</h1><p>Tiga.</p></body></html>`,
        ),
      ]
    : [
        xml(
          `<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Satu</title></head><body>` +
            `<h1>Bab Satu</h1><p>Halo <em>dunia</em>.</p><ul><li>Butir</li></ul></body></html>`,
        ),
        xml(
          `<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Dua</title></head><body>` +
            `<h1>Bab Dua</h1><p>Isi kedua.</p></body></html>`,
        ),
      ];
  const manifest = chapters
    .map((_, index) => `<item id="ch${index + 1}" href="text/s${index + 1}.xhtml" media-type="application/xhtml+xml"/>`)
    .join("");
  const spine = chapters.map((_, index) => `<itemref idref="ch${index + 1}"/>`).join("");
  const opf = xml(
    `<package xmlns="http://www.idpf.org/2007/opf" version="3.0">` +
      `<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Buku EPUB</dc:title><dc:creator>Penulis EPUB</dc:creator></metadata>` +
      `<manifest>${manifest}<item id="cover-img" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/></manifest>` +
      `<spine>${spine}</spine></package>`,
  );
  const entries: Array<{ name: string; data: string | Uint8Array }> = [
    { name: "mimetype", data: "application/epub+zip" },
    { name: "META-INF/container.xml", data: container },
    { name: "OEBPS/content.opf", data: opf },
    { name: "OEBPS/images/cover.jpg", data: new Uint8Array([0xff, 0xd8, 0xff, 0xd9]) },
  ];
  chapters.forEach((data, index) => entries.push({ name: `OEBPS/text/s${index + 1}.xhtml`, data }));
  if (options.drm) {
    entries.push({
      name: "META-INF/encryption.xml",
      data: xml(
        `<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" xmlns:enc="http://www.w3.org/2001/04/xmlenc#">` +
          `<enc:EncryptedData><enc:CipherData><enc:CipherReference URI="OEBPS/text/s1.xhtml"/></enc:CipherData></enc:EncryptedData></encryption>`,
      ),
    });
  }
  return zip(entries);
}

describe("impor DOCX", () => {
  it("membaca judul, penulis, bab, heading, butir, gaya, dan sampul thumbnail", async () => {
    const bytes = buildDocx({ withThumbnail: true });
    const draft = await readImportFile("abaikan.docx", bytes);
    expect(draft.format).toBe("docx");
    expect(draft.title).toBe("Buku Dokumen");
    expect(draft.author).toBe("Penulis Word");
    expect(draft.chapters.map((chapter) => chapter.title)).toEqual(["Bab Satu", "Bab Dua"]);
    const first = draft.chapters[0];
    expect(first.body).toContain("Halo tebal dan miring.");
    expect(styleAt(first.body, first.spans, "BOLD", "tebal")).toBe(true);
    expect(styleAt(first.body, first.spans, "ITALIC", "miring")).toBe(true);
    expect(styleAt(first.body, first.spans, "BULLET", "Butir satu")).toBe(true);
    const second = draft.chapters[1];
    expect(styleAt(second.body, second.spans, "HEADING", "Subjudul")).toBe(true);
    expect(second.body).toContain("Isi bab dua.");
    expect(draft.coverImage).toMatch(/^data:image\/jpeg;base64,/);
  });

  it("menolak DOCX rusak atau tanpa isi dokumen", async () => {
    await expect(readImportFile("rusak.docx", buildDocx({ withBody: false }))).rejects.toThrow(ImportError);
    await expect(readImportFile("rusak.docx", utf8("bukan zip"))).rejects.toThrow(ImportError);
  });
});

describe("impor EPUB", () => {
  it("membaca metadata, bab per bagian spine, gaya, dan sampul", async () => {
    const draft = await readImportFile("buku.epub", buildEpub());
    expect(draft.format).toBe("epub");
    expect(draft.title).toBe("Buku EPUB");
    expect(draft.author).toBe("Penulis EPUB");
    expect(draft.chapters.map((chapter) => chapter.title)).toEqual(["Bab Satu", "Bab Dua"]);
    const first = draft.chapters[0];
    expect(first.body).toContain("Halo dunia.");
    expect(styleAt(first.body, first.spans, "ITALIC", "dunia")).toBe(true);
    expect(styleAt(first.body, first.spans, "BULLET", "Butir")).toBe(true);
    expect(draft.chapters[1].body).toContain("Isi kedua.");
    expect(draft.coverImage).toMatch(/^data:image\/jpeg;base64,/);
    expect(draft.coverSource).toBe(draft.coverImage);
  });

  it("EPUB satu spine dipecah menurut heading", async () => {
    const draft = await readImportFile("tunggal.epub", buildEpub({ singleSpine: true }));
    expect(draft.chapters.map((chapter) => chapter.title)).toEqual(["Bab A", "Bab B"]);
    expect(draft.chapters[0].body).toContain("Satu dua.");
  });

  it("menolak EPUB ber-DRM dan paket rusak", async () => {
    await expect(readImportFile("drm.epub", buildEpub({ drm: true }))).rejects.toThrow("DRM");
    await expect(readImportFile("rusak.epub", utf8("bukan zip"))).rejects.toThrow(ImportError);
  });
});
