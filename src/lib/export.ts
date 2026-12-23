/**
 * Daftar format ekspor dan pembangun berkasnya: PDF, DOCX, EPUB, HTML,
 * gambar panjang (PNG / ZIP), Markdown, dan teks polos.
 */

import { parseBlocks } from "./blocks";
import type { Block, Run } from "./blocks";
import type { ExportDocument, ExportSection } from "./canvas";
import {
  IMAGE_METRICS,
  PAPER_EXPORT,
  buildFlow,
  drawFlowBlock,
  paginateFlow,
} from "./canvas";
import { coverPalette, drawCover, loadImage } from "./covers";
import { buildDocx } from "./docx";
import { buildEpub } from "./epub";
import { exportFontBytes, loadExportFontCss } from "./fonts";
import { buildPdf } from "./pdf";
import { richToMarkdown } from "./richtext";
import type { AppData, Book, Chapter, StyleSpan } from "./types";
import { countWords, escapeHtml, slugify } from "./text";
import { createZip } from "./zip";

export type ExportFormatKey = "pdf" | "docx" | "epub" | "html" | "png" | "markdown" | "text";

export interface ExportFormat {
  key: ExportFormatKey;
  label: string;
  detail: string;
  extension: string;
  mime: string;
}

export const EXPORT_FORMATS: ExportFormat[] = [
  { key: "pdf", label: "PDF", detail: "Halaman A4 dengan nomor halaman, siap cetak", extension: "pdf", mime: "application/pdf" },
  {
    key: "docx",
    label: "Word (DOCX)",
    detail: "Dokumen yang bisa disunting di Word atau LibreOffice",
    extension: "docx",
    mime: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  },
  { key: "epub", label: "EPUB", detail: "Buku digital untuk pembaca e-book", extension: "epub", mime: "application/epub+zip" },
  { key: "html", label: "HTML", detail: "Satu halaman web mandiri, bisa dibuka di peramban", extension: "html", mime: "text/html" },
  { key: "png", label: "Gambar", detail: "Satu gambar panjang; gambar dipisah bila naskah sangat panjang", extension: "png", mime: "image/png" },
  { key: "markdown", label: "Markdown", detail: "Teks dengan penanda ** dan #", extension: "md", mime: "text/markdown" },
  { key: "text", label: "Teks polos", detail: "Tanpa penanda, mudah ditempel di tempat lain", extension: "txt", mime: "text/plain" },
];

export function exportFormat(key: ExportFormatKey): ExportFormat {
  return EXPORT_FORMATS.find((format) => format.key === key) ?? EXPORT_FORMATS[0];
}

/* ---------- Dokumen ekspor dari data pustaka ---------- */

export function orderedChapters(data: AppData, book: Book): Chapter[] {
  const active = data.chapters.filter((chapter) => chapter.bookId === book.id && chapter.deletedAt === null);
  const byOrder = (a: Chapter, b: Chapter) => a.order - b.order || a.createdAt - b.createdAt;
  const result: Chapter[] = [];
  for (const volume of book.volumes) {
    result.push(...active.filter((chapter) => chapter.volumeId === volume.id).sort(byOrder));
  }
  result.push(...active.filter((chapter) => chapter.volumeId === null).sort(byOrder));
  return result;
}

function authorName(data: AppData, book: Book): string {
  const own = book.author.trim();
  if (own) return own;
  return data.settings.profile.penName.trim() || data.settings.profile.fullName.trim() || "";
}

function sectionOf(chapter: Chapter): ExportSection {
  return { title: chapter.title, body: chapter.body, spans: chapter.spans };
}

export function documentForBook(data: AppData, book: Book): ExportDocument {
  const author = authorName(data, book);
  return {
    title: book.title,
    author,
    cover: { image: book.coverImage, cover: book.cover, title: book.title, author },
    sections: orderedChapters(data, book).map(sectionOf),
  };
}

export function documentForChapter(data: AppData, book: Book, chapter: Chapter): ExportDocument {
  return {
    title: chapter.title,
    author: authorName(data, book),
    sections: [{ title: chapter.title, body: chapter.body, spans: chapter.spans }],
  };
}

export function documentForLibrary(data: AppData): ExportDocument {
  const sections: ExportSection[] = [];
  for (const book of data.books) {
    if (book.deletedAt !== null) continue;
    for (const chapter of orderedChapters(data, book)) {
      sections.push({
        title: `${book.title} — ${chapter.title}`,
        body: chapter.body,
        spans: chapter.spans,
      });
    }
  }
  return {
    title: "Pustaka Gydust",
    author: data.settings.profile.penName.trim() || data.settings.profile.fullName.trim(),
    sections,
  };
}

export function documentStats(doc: ExportDocument): { words: number; chapters: number } {
  return {
    words: doc.sections.reduce((sum, section) => sum + countWords(section.body), 0),
    chapters: doc.sections.length,
  };
}

export function documentHasContent(doc: ExportDocument): boolean {
  return doc.sections.some((section) => section.body.trim().length > 0 || section.title.trim().length > 0);
}

/* ---------- HTML, Markdown, teks polos ---------- */

function runsHtml(runs: Run[]): string {
  return runs
    .map((item) => {
      let text = escapeHtml(item.text);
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
      return `<hr />`;
    default:
      return `<p>${runsHtml(block.runs)}</p>`;
  }
}

function fontStack(label: string): string {
  return `'${label.replace(/'/g, "")}', Georgia, "Times New Roman", serif`;
}

function buildHtml(doc: ExportDocument, fontLabel: string): Blob {
  const title = doc.title.trim() || "Tanpa judul";
  const palette = PAPER_EXPORT;
  const cover = doc.cover?.image
    ? `<div class="cover"><img src="${doc.cover.image}" alt="${escapeHtml(title)}"/></div>`
    : "";
  const sections = doc.sections
    .map((section, index) => {
      const repeated = doc.sections.length === 1 && section.title === doc.title;
      const heading =
        !repeated && section.title.trim() ? `<h2 class="section">${escapeHtml(section.title.trim())}</h2>` : "";
      const markdown = richToMarkdown(section.body, section.spans);
      const body = parseBlocks(markdown).map(blockHtml).join("\n");
      const byline = index === 0 && doc.author.trim() ? `<p class="byline">${escapeHtml(doc.author.trim())}</p>` : "";
      return `<section>${heading}${byline}${body}</section>`;
    })
    .join("\n");
  const header = doc.cover
    ? `<h1 class="book-title">${escapeHtml(title)}</h1>`
    : `<h1>${escapeHtml(title)}</h1>${doc.author.trim() ? `<p class="byline">${escapeHtml(doc.author.trim())}</p>` : ""}`;
  const html = `<!doctype html>
<html lang="id">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1"/>
<title>${escapeHtml(title)}</title>
<style>
  :root { color-scheme: light; }
  body { margin: 0; background: ${palette.bg}; color: ${palette.ink}; font-family: ${fontStack(fontLabel)}; line-height: 1.7; }
  main { max-width: 720px; margin: 0 auto; padding: 48px 24px 72px; }
  h1 { font-size: 2.1em; line-height: 1.2; margin: 0 0 .35em; }
  .book-title { margin-top: 1.4em; font-size: 1.5em; color: ${palette.muted}; }
  h2.section { font-size: 1.45em; margin: 1.6em 0 .6em; }
  h2, h3, h4 { line-height: 1.3; margin: 1.4em 0 .5em; }
  p { margin: 0 0 .9em; }
  .byline { color: ${palette.muted}; font-style: italic; margin-bottom: 1.8em; }
  blockquote { margin: 1.1em 0; padding-left: 1em; border-left: 3px solid ${palette.accent}; color: ${palette.muted}; font-style: italic; }
  code { font-family: ui-monospace, Menlo, monospace; font-size: .92em; background: #e3eee8; padding: .05em .25em; }
  hr { border: 0; border-top: 1px solid ${palette.border}; margin: 1.6em 0; }
  ul { padding-left: 1.3em; margin: .4em 0 .9em; }
  .cover img { width: 100%; max-width: 420px; height: auto; display: block; margin: 0 auto 28px; border-radius: 8px; }
  @media (max-width: 600px) { main { padding: 28px 16px 48px; } }
</style>
</head>
<body>
<main>
${cover}
${header}
${sections}
</main>
</body>
</html>
`;
  return new Blob([html], { type: "text/html;charset=utf-8" });
}

function buildMarkdown(doc: ExportDocument): Blob {
  const title = doc.title.trim() || "Tanpa judul";
  const parts: string[] = [`# ${title}`];
  if (doc.author.trim()) parts.push(`*${doc.author.trim()}*`);
  for (const section of doc.sections) {
    const repeated = doc.sections.length === 1 && section.title === doc.title;
    if (!repeated && section.title.trim()) parts.push(`## ${section.title.trim()}`);
    const markdown = richToMarkdown(section.body, section.spans);
    if (markdown.trim()) parts.push(markdown);
  }
  return new Blob([`${parts.join("\n\n")}\n`], { type: "text/markdown;charset=utf-8" });
}

function plainFromMarkdown(markdown: string): string {
  return parseBlocks(markdown)
    .map((block) => {
      const text = block.runs.map((run) => run.text).join("");
      if (block.kind === "bullet") return `• ${text}`;
      return text;
    })
    .filter((line) => line.length > 0)
    .join("\n\n");
}

function buildText(doc: ExportDocument): Blob {
  const title = doc.title.trim() || "Tanpa judul";
  const parts: string[] = [title];
  if (doc.author.trim()) parts.push(doc.author.trim());
  for (const section of doc.sections) {
    const repeated = doc.sections.length === 1 && section.title === doc.title;
    if (!repeated && section.title.trim()) parts.push(section.title.trim());
    const plain = plainFromMarkdown(richToMarkdown(section.body, section.spans));
    if (plain) parts.push(plain);
  }
  return new Blob([`${parts.join("\n\n")}\n`], { type: "text/plain;charset=utf-8" });
}

/* ---------- Gambar panjang ---------- */

const IMG_WIDTH = 900;
const IMG_PAD = 72;
const IMG_FOOTER = 64;
const IMG_MAX_PAGE = 9000;
const IMG_COVER_HEIGHT = 1200;

async function blobFromCanvas(canvas: HTMLCanvasElement): Promise<Blob> {
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/png"));
  if (!blob) throw new Error("Gambar tidak bisa dibuat.");
  return blob;
}

/** Gambar panjang bertema; dipecah menjadi beberapa PNG bila melebihi 9.000 px. */
async function buildImages(doc: ExportDocument, fontKey: string): Promise<Blob[]> {
  await document.fonts.ready;
  const fontFamily = await loadExportFontCss(fontKey);
  const palette = PAPER_EXPORT;
  const images: Blob[] = [];

  const measureCanvas = document.createElement("canvas");
  measureCanvas.width = 16;
  measureCanvas.height = 16;
  const measureCtx = measureCanvas.getContext("2d");
  if (!measureCtx) throw new Error("Peramban ini tidak bisa menggambar.");
  const contentWidth = IMG_WIDTH - IMG_PAD * 2;
  const flow = buildFlow(measureCtx, doc, contentWidth, fontFamily, palette, IMAGE_METRICS);
  const pageHeight = IMG_MAX_PAGE - IMG_PAD - IMG_FOOTER;
  const chunks = paginateFlow(flow, pageHeight);

  // Hitung tinggi tiap halaman agar tidak ada ruang kosong berlebih.
  const heights = chunks.map((chunk) => {
    const used = chunk.reduce((sum, block) => {
      if (block.kind === "rule") return sum + block.before + 1 + block.after;
      return sum + block.before + block.lines.length * block.size * block.lineHeight + block.after;
    }, 0);
    return Math.min(IMG_MAX_PAGE, Math.max(IMG_PAD * 2 + 120, IMG_PAD * 2 + used + IMG_FOOTER));
  });

  const coverPages = doc.cover ? 1 : 0;
  const total = chunks.length + coverPages;

  if (doc.cover) {
    const canvas = document.createElement("canvas");
    canvas.width = IMG_WIDTH;
    canvas.height = IMG_COVER_HEIGHT;
    const ctx = canvas.getContext("2d");
    if (!ctx) throw new Error("Peramban ini tidak bisa menggambar.");
    const image = doc.cover.image ? await loadImage(doc.cover.image) : null;
    if (image) {
      ctx.fillStyle = coverPalette(doc.cover.cover).top;
      ctx.fillRect(0, 0, IMG_WIDTH, IMG_COVER_HEIGHT);
    }
    drawCover(
      ctx,
      0,
      0,
      IMG_WIDTH,
      IMG_COVER_HEIGHT,
      {
        image: doc.cover.image,
        palette: coverPalette(doc.cover.cover),
        title: doc.cover.title,
        author: doc.cover.author,
      },
      image,
    );
    ctx.fillStyle = image ? "rgba(255,255,255,0.85)" : palette.muted;
    ctx.textAlign = "center";
    ctx.font = "400 20px system-ui, sans-serif";
    ctx.fillText("1", IMG_WIDTH / 2, IMG_COVER_HEIGHT - 34);
    ctx.textAlign = "left";
    images.push(await blobFromCanvas(canvas));
  }

  for (const [index, chunk] of chunks.entries()) {
    const height = heights[index] ?? IMG_PAD * 2 + 200;
    const canvas = document.createElement("canvas");
    canvas.width = IMG_WIDTH;
    canvas.height = height;
    const ctx = canvas.getContext("2d");
    if (!ctx) throw new Error("Peramban ini tidak bisa menggambar.");
    ctx.fillStyle = palette.bg;
    ctx.fillRect(0, 0, IMG_WIDTH, height);
    let y = IMG_PAD;
    for (const block of chunk) y += drawFlowBlock(ctx, block, IMG_PAD, y, fontFamily);
    ctx.fillStyle = palette.muted;
    ctx.textAlign = "center";
    ctx.font = "400 20px system-ui, sans-serif";
    ctx.fillText(`${index + 1 + coverPages} / ${total}`, IMG_WIDTH / 2, height - 34);
    ctx.textAlign = "left";
    images.push(await blobFromCanvas(canvas));
  }

  return images;
}

/* ---------- API ekspor ---------- */

export interface ExportResult {
  blob: Blob;
  filename: string;
  /** Jumlah gambar bila format PNG dipecah menjadi ZIP. */
  imageCount?: number;
}

export async function buildExport(
  doc: ExportDocument,
  formatKey: ExportFormatKey,
  fontKey: string,
  fontLabel: string,
): Promise<ExportResult> {
  const base = slugify(doc.title.trim() || "tanpa-judul");
  if (formatKey === "pdf") {
    return { blob: await buildPdf(doc, fontKey), filename: `${base}.pdf` };
  }
  if (formatKey === "docx") {
    return { blob: await buildDocx(doc), filename: `${base}.docx` };
  }
  if (formatKey === "epub") {
    return { blob: await buildEpub(doc, await exportFontBytes(fontKey)), filename: `${base}.epub` };
  }
  if (formatKey === "html") {
    return { blob: buildHtml(doc, fontLabel), filename: `${base}.html` };
  }
  if (formatKey === "markdown") {
    return { blob: buildMarkdown(doc), filename: `${base}.md` };
  }
  if (formatKey === "text") {
    return { blob: buildText(doc), filename: `${base}.txt` };
  }
  const images = await buildImages(doc, fontKey);
  if (images.length === 1) {
    return { blob: images[0], filename: `${base}.png`, imageCount: 1 };
  }
  // Isi berkas gambar perlu dibaca sebagai ArrayBuffer sebelum masuk ZIP.
  const filled = await Promise.all(
    images.map(async (blob, index) => ({
      name: `${base}-${index + 1}.png`,
      data: new Uint8Array(await blob.arrayBuffer()),
    })),
  );
  const zip = createZip(filled);
  return {
    blob: new Blob([zip], { type: "application/zip" }),
    filename: `${base}.zip`,
    imageCount: images.length,
  };
}

/** Perkiraan jumlah gambar untuk teks bantuan di lembar ekspor. */
export function estimateImageCount(doc: ExportDocument): number {
  const chars = doc.sections.reduce((sum, section) => sum + section.body.length, 0);
  const cover = doc.cover ? 1 : 0;
  return cover + Math.max(1, Math.ceil(chars / 9000));
}

export type { StyleSpan };
