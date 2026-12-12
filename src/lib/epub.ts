import { imageFromDataUrl, toBlocks, type Block } from "./blocks";
import type { Doc } from "./types";
import { countWords, formatDate, slugify } from "./text";
import { createZip, type ZipEntry } from "./zip";

function xml(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function blockHtml(block: Block): string {
  switch (block.kind) {
    case "h1":
      return `<h2>${xml(block.text)}</h2>`;
    case "h2":
      return `<h3>${xml(block.text)}</h3>`;
    case "h3":
      return `<h4>${xml(block.text)}</h4>`;
    case "quote":
      return `<blockquote><p>${xml(block.text)}</p></blockquote>`;
    default:
      return `<p>${xml(block.text)}</p>`;
  }
}

const STYLE = `body { font-family: serif; line-height: 1.7; margin: 0 6%; }
h1 { font-size: 1.8em; line-height: 1.25; }
h2 { font-size: 1.4em; margin: 1.6em 0 .4em; }
h3 { font-size: 1.2em; margin: 1.4em 0 .4em; }
h4 { font-size: 1.05em; margin: 1.2em 0 .4em; }
p { margin: 0 0 .9em; }
blockquote { margin: 1.4em 0; padding-left: 1em; border-left: 3px solid #999; font-style: italic; color: #444; }
.meta { font-family: sans-serif; font-size: .8em; letter-spacing: .08em; text-transform: uppercase; color: #777; }
.byline { font-family: sans-serif; font-size: .9em; color: #555; margin-bottom: 2.4em; }
img { max-width: 100%; }
.cover { margin: 0; padding: 0; text-align: center; }
`;

export interface EpubInput {
  doc: Doc;
  bookTitle: string;
  author: string;
  cover?: string;
}

/** Bangun EPUB 3 dengan sampul, judul, dan isi naskah. */
export async function buildEpub({ doc, bookTitle, author, cover }: EpubInput): Promise<Blob> {
  const image = cover ? imageFromDataUrl(cover) : null;
  const hasImage = image !== null;
  const title = doc.title.trim() || "Tanpa judul";
  const identifier = `urn:uuid:${crypto.randomUUID()}`;
  const modified = new Date().toISOString().replace(/\.\d{3}Z$/, "Z");
  const paragraphs = toBlocks(doc).map(blockHtml).join("\n");

  const container =
    `<?xml version="1.0" encoding="UTF-8"?>` +
    `<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">` +
    `<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>` +
    `</container>`;

  const coverXhtml =
    `<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE html>` +
    `<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="id" xml:lang="id">` +
    `<head><title>Sampul</title><link rel="stylesheet" type="text/css" href="style.css"/></head>` +
    `<body class="cover"><img src="sampul.jpeg" alt="${xml(title)}"/></body></html>`;

  const chapter =
    `<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE html>` +
    `<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="id" xml:lang="id">` +
    `<head><title>${xml(title)}</title><link rel="stylesheet" type="text/css" href="style.css"/></head>` +
    `<body><p class="meta">${xml(bookTitle)}</p><h1>${xml(title)}</h1>` +
    `<p class="byline">${xml(author)} · ${xml(formatDate(doc.updatedAt))} · ${countWords(doc.body).toLocaleString("id-ID")} kata</p>` +
    `${paragraphs}</body></html>`;

  const nav =
    `<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE html>` +
    `<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="id" xml:lang="id">` +
    `<head><title>Daftar isi</title></head><body><nav epub:type="toc" id="toc"><h1>Daftar isi</h1><ol>` +
    `<li><a href="chapter.xhtml">${xml(title)}</a></li></ol></nav></body></html>`;

  const manifestCover = hasImage
    ? `<item id="cover-image" href="sampul.jpeg" media-type="image/jpeg" properties="cover-image"/>` +
      `<item id="cover" href="cover.xhtml" media-type="application/xhtml+xml"/>`
    : "";
  const spineCover = hasImage ? `<itemref idref="cover"/>` : "";

  const opf =
    `<?xml version="1.0" encoding="UTF-8"?>` +
    `<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id">` +
    `<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">` +
    `<dc:identifier id="pub-id">${identifier}</dc:identifier>` +
    `<dc:title>${xml(title)}</dc:title>` +
    `<dc:creator>${xml(author || "Tanpa penulis")}</dc:creator>` +
    `<dc:language>id</dc:language>` +
    `<dc:description>${xml(bookTitle)}</dc:description>` +
    `<meta property="dcterms:modified">${modified}</meta>` +
    `</metadata><manifest>` +
    `<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>` +
    `<item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/>` +
    `<item id="style" href="style.css" media-type="text/css"/>` +
    manifestCover +
    `</manifest><spine>` +
    spineCover +
    `<itemref idref="nav"/><itemref idref="chapter"/></spine></package>`;

  const entries: ZipEntry[] = [
    { name: "mimetype", data: "application/epub+zip", store: true },
    { name: "META-INF/container.xml", data: container },
    { name: "OEBPS/content.opf", data: opf },
    { name: "OEBPS/nav.xhtml", data: nav },
    { name: "OEBPS/chapter.xhtml", data: chapter },
    { name: "OEBPS/style.css", data: STYLE },
  ];
  if (hasImage) {
    entries.push({ name: "OEBPS/cover.xhtml", data: coverXhtml });
    if (image) entries.push({ name: "OEBPS/sampul.jpeg", data: image.bytes });
  }

  return new Blob([createZip(entries)], { type: "application/epub+zip" });
}

export function epubFileName(doc: Doc): string {
  return `${slugify(doc.title.trim() || "tanpa-judul")}.epub`;
}
