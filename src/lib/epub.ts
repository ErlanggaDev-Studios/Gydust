/** Ekspor EPUB 3: sampul, daftar isi, satu XHTML per bab, dan font tersemat. */

import { parseBlocks } from "./blocks";
import type { Block, Run } from "./blocks";
import type { ExportDocument } from "./canvas";
import { jpegFromDataUrl } from "./covers";
import { richToMarkdown } from "./richtext";
import { createZip, type ZipEntry } from "./zip";

function xml(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function runsHtml(runs: Run[]): string {
  return runs
    .map((item) => {
      let text = xml(item.text);
      if (item.code) text = `<code>${text}</code>`;
      if (item.italic) text = `<em>${text}</em>`;
      if (item.bold) text = `<strong>${text}</strong>`;
      return text;
    })
    .join("");
}

function blockHtml(block: Block): string {
  switch (block.kind) {
    case "h1":
      return `<h2>${runsHtml(block.runs)}</h2>`;
    case "h2":
      return `<h3>${runsHtml(block.runs)}</h3>`;
    case "h3":
      return `<h4>${runsHtml(block.runs)}</h4>`;
    case "quote":
      return `<blockquote><p>${runsHtml(block.runs)}</p></blockquote>`;
    case "bullet":
      return `<ul><li>${runsHtml(block.runs)}</li></ul>`;
    case "rule":
      return `<hr/>`;
    default:
      return `<p>${runsHtml(block.runs)}</p>`;
  }
}

function style(embedded: boolean): string {
  const family = embedded ? "'LibratamentumFont', Georgia, serif" : "Georgia, \"Times New Roman\", serif";
  // Font sisipan hanya punya satu bobot normal. Tanpa penjaga ini, pembaca
  // e-book membuat tebal tiruan pada heading dan <strong> sehingga huruf tampak dobel.
  const face = embedded
    ? "@font-face{font-family:'LibratamentumFont';src:url('fonts/libratamentum.ttf');font-weight:400;font-style:normal;}\n"
    : "";
  const guard = embedded
    ? "font-weight:400;font-synthesis:none;-webkit-font-synthesis:none;"
    : "";
  const boldGuard = embedded
    ? "h1,h2,h3,h4,strong,b{font-weight:400;font-synthesis:none;-webkit-font-synthesis:none;}\n"
    : "";
  return (
    face +
    `body{font-family:${family};${guard}line-height:1.7;margin:0;padding:1.4em;color:#241f18;background:#f4efe4;}
h1{font-size:1.7em;line-height:1.25;margin:0 0 .4em;}
.byline{font-family:system-ui,sans-serif;font-style:italic;color:#5a5142;margin:0 0 1.6em;}
h2{font-size:1.35em;margin:1.6em 0 .6em;}
h3{font-size:1.15em;margin:1.3em 0 .5em;}
h4{font-size:1.05em;margin:1.2em 0 .5em;}
p{margin:0 0 .85em;}
blockquote{margin:1em 0;padding-left:1em;border-left:3px solid #1f6b5a;color:#5a5142;font-style:italic;}
code{font-family:monospace;font-size:.92em;background:#e3eee8;padding:.05em .25em;}
hr{border:0;border-top:1px solid #cfc4b1;margin:1.5em 0;}
ul{padding-left:1.3em;margin:.4em 0 .85em;}
${boldGuard}.cover{margin:0;padding:0;text-align:center;background:#f4efe4;}
.cover img{max-width:100%;height:auto;}`
  );
}

function uuidFrom(text: string): string {
  // UUID deterministik ala UUID.nameUUIDFromBytes.
  let hash = 0x811c9dc5;
  const bytes: number[] = [];
  for (let i = 0; i < 16; i += 1) {
    for (const char of text) {
      hash ^= char.charCodeAt(0);
      hash = Math.imul(hash, 0x01000193) >>> 0;
    }
    bytes.push((hash >>> (i % 24)) & 0xff);
  }
  bytes[6] = (bytes[6] & 0x0f) | 0x30;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = bytes.map((value) => value.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

export async function buildEpub(doc: ExportDocument, fontBytes: ArrayBuffer | null): Promise<Blob> {
  const sections = doc.sections.length > 0 ? doc.sections : [{ title: doc.title || "Tanpa judul", body: "", spans: [] }];
  const cover = doc.cover?.image ? await jpegFromDataUrl(doc.cover.image, 600) : null;
  const hasCover = cover !== null;
  const hasFont = fontBytes !== null && fontBytes.byteLength > 0;
  const modified = new Date().toISOString().replace(/\.\d{3}Z$/, "Z");
  const title = doc.title.trim() || "Tanpa judul";

  const container =
    `<?xml version="1.0" encoding="UTF-8"?>` +
    `<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">` +
    `<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>`;

  const manifest: string[] = [
    `<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>`,
    `<item id="css" href="style.css" media-type="text/css"/>`,
  ];
  if (hasFont) manifest.push(`<item id="font" href="fonts/libratamentum.ttf" media-type="font/ttf"/>`);
  if (hasCover) manifest.push(`<item id="cover-image" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>`);
  sections.forEach((_, index) => {
    manifest.push(`<item id="ch${index + 1}" href="text/s${index + 1}.xhtml" media-type="application/xhtml+xml"/>`);
  });

  const opf =
    `<?xml version="1.0" encoding="UTF-8"?>` +
    `<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id" xml:lang="id">` +
    `<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">` +
    `<dc:identifier id="pub-id">urn:uuid:${uuidFrom(`${doc.title}${sections.length}`)}</dc:identifier>` +
    `<dc:title>${xml(title)}</dc:title>` +
    `<dc:language>id</dc:language>` +
    `<dc:creator>${xml(doc.author)}</dc:creator>` +
    `<meta property="dcterms:modified">${modified}</meta>` +
    `</metadata><manifest>${manifest.join("")}</manifest><spine>` +
    sections.map((_, index) => `<itemref idref="ch${index + 1}"/>`).join("") +
    `</spine></package>`;

  const nav =
    `<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE html>` +
    `<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="id">` +
    `<head><meta charset="utf-8"/><title>Daftar isi</title><link rel="stylesheet" type="text/css" href="style.css"/></head>` +
    `<body><nav epub:type="toc" id="toc"><h1>Daftar isi</h1><ol>` +
    sections
      .map((section, index) => `<li><a href="text/s${index + 1}.xhtml">${xml(section.title.trim() || `Bab ${index + 1}`)}</a></li>`)
      .join("") +
    `</ol></nav></body></html>`;

  const chapterXhtml = (index: number): string => {
    const section = sections[index];
    const sectionTitle = section.title.trim() || "Tanpa judul";
    const repeated = sections.length === 1 && section.title === doc.title;
    const heading = repeated ? title : sectionTitle;
    const markdown = richToMarkdown(section.body, section.spans);
    const bodyHtml = parseBlocks(markdown).map(blockHtml).join("\n");
    return (
      `<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE html>` +
      `<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="id">` +
      `<head><meta charset="utf-8"/><title>${xml(sectionTitle)}</title><link rel="stylesheet" type="text/css" href="../style.css"/></head>` +
      `<body><section epub:type="chapter"><h1>${xml(heading)}</h1>` +
      (index === 0 && doc.author.trim() ? `<p class="byline">${xml(doc.author.trim())}</p>` : "") +
      `${bodyHtml}</section></body></html>`
    );
  };

  const entries: ZipEntry[] = [
    { name: "mimetype", data: "application/epub+zip", store: true },
    { name: "META-INF/container.xml", data: container },
    { name: "OEBPS/content.opf", data: opf },
    { name: "OEBPS/nav.xhtml", data: nav },
    { name: "OEBPS/style.css", data: style(hasFont) },
  ];
  if (hasCover && cover) entries.push({ name: "OEBPS/images/cover.jpg", data: cover.bytes });
  if (hasFont && fontBytes) entries.push({ name: "OEBPS/fonts/libratamentum.ttf", data: new Uint8Array(fontBytes) });
  sections.forEach((_, index) => {
    entries.push({ name: `OEBPS/text/s${index + 1}.xhtml`, data: chapterXhtml(index) });
  });

  return new Blob([createZip(entries)], { type: "application/epub+zip" });
}
