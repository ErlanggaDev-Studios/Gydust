import { describe, expect, it } from "vitest";
import { buildEpub } from "./epub";
import { parseBlocks } from "./blocks";
import type { ExportDocument } from "./canvas";
import { readZip } from "./zip";

const decoder = new TextDecoder();

function sampleDocument(): ExportDocument {
  return {
    title: "Hujan di Kota Tua",
    author: "Nara Wisesa",
    sections: [
      {
        title: "Bab Satu",
        body: "# Judul Tebal\n\nTeks **tebal** dan *miring* di sini.",
        spans: [],
      },
    ],
  };
}

async function epubEntries(font: Uint8Array | null): Promise<Map<string, string>> {
  const fontBytes = font ? (font.buffer.slice(font.byteOffset, font.byteOffset + font.byteLength) as ArrayBuffer) : null;
  const blob = await buildEpub(sampleDocument(), fontBytes);
  const zip = await readZip(new Uint8Array(await blob.arrayBuffer()));
  return new Map([...zip.entries()].map(([name, data]) => [name, decoder.decode(data)]));
}

describe("buildEpub", () => {
  it("menonaktifkan tebal tiruan saat font sisipan hanya satu bobot", async () => {
    const parts = await epubEntries(new Uint8Array([1, 2, 3, 4]));
    const css = parts.get("OEBPS/style.css") ?? "";
    expect(css).toContain("@font-face");
    expect(css).toContain("font-weight:400");
    expect(css).toContain("font-synthesis:none");
    expect(css).toMatch(/h1,h2,h3,h4,strong,b\{[^}]*font-weight:400/);
    expect(css).toMatch(/h1,h2,h3,h4,strong,b\{[^}]*font-synthesis:none/);
  });

  it("tidak mengubah bobot heading saat tanpa font sisipan", async () => {
    const parts = await epubEntries(null);
    const css = parts.get("OEBPS/style.css") ?? "";
    expect(css).not.toContain("@font-face");
    expect(css).not.toContain("font-synthesis");
  });

  it("OPF valid: semua item manifest ada di dalam EPUB", async () => {
    const parts = await epubEntries(new Uint8Array([1, 2, 3, 4]));
    const opf = parts.get("OEBPS/content.opf") ?? "";
    const hrefs = [...opf.matchAll(/href="([^"]+)"/g)].map((match) => match[1]);
    expect(hrefs.length).toBeGreaterThan(0);
    expect(hrefs).toContain("fonts/libratamentum.ttf");
    expect(hrefs).toContain("style.css");
    for (const href of hrefs) {
      expect(parts.has(`OEBPS/${href}`)).toBe(true);
    }
    // Semua itemref spine menunjuk item manifest.
    const ids = new Set([...opf.matchAll(/<item id="([^"]+)"/g)].map((match) => match[1]));
    for (const [, idref] of opf.matchAll(/<itemref idref="([^"]+)"/g)) {
      expect(ids.has(idref)).toBe(true);
    }
  });

  it("XHTML tetap bertanda kurung seimbang dan teks tebal memakai strong", async () => {
    const parts = await epubEntries(new Uint8Array([1, 2, 3, 4]));
    const xhtml = parts.get("OEBPS/text/s1.xhtml") ?? "";
    expect(xhtml.startsWith('<?xml version="1.0" encoding="UTF-8"?>')).toBe(true);
    expect(xhtml).toContain("<strong>tebal</strong>");
    expect(xhtml).toContain("<em>miring</em>");
    expect(xhtml.match(/<h2>/g)?.length).toBe(1);
    expect(xhtml.match(/<\/h2>/g)?.length).toBe(1);
    // Tag pembuka dan penutup utama seimbang.
    for (const tag of ["html", "head", "body", "section"]) {
      expect(xhtml.match(new RegExp(`<${tag}[ >]`, "g"))?.length ?? 0).toBe(
        xhtml.match(new RegExp(`</${tag}>`, "g"))?.length ?? 0,
      );
    }
    // Pembaca Markdown tetap menghasilkan blok yang dipakai XHTML.
    expect(parseBlocks("# Judul").length).toBe(1);
  });
});
