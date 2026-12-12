import { imageFromDataUrl, toBlocks, type Block } from "./blocks";
import type { Doc } from "./types";
import { countWords, formatDate, slugify } from "./text";

/** Huruf inti PDF. Tidak perlu ditanam, jadi berkas tetap kecil. */
const FONTS = {
  body: "Times-Roman",
  bold: "Times-Bold",
  italic: "Times-Italic",
  sans: "Helvetica",
  sansBold: "Helvetica-Bold",
} as const;

type FontKey = keyof typeof FONTS;

/** Nama sumber daya di halaman. Objek font ada di nomor 3 sampai 7. */
const FONT_RESOURCES: Record<FontKey, string> = {
  body: "F1",
  bold: "F2",
  italic: "F3",
  sans: "F4",
  sansBold: "F5",
};

const PAGE_WIDTH = 595.28;
const PAGE_HEIGHT = 841.89;
const MARGIN = 56;
const CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2;

const WIN_ANSI: Record<string, number> = {
  "€": 0x80, "‚": 0x82, "ƒ": 0x83, "„": 0x84, "…": 0x85, "†": 0x86, "‡": 0x87,
  "ˆ": 0x88, "‰": 0x89, "Š": 0x8a, "‹": 0x8b, "Œ": 0x8c, "Ž": 0x8e, "‘": 0x91,
  "’": 0x92, "“": 0x93, "”": 0x94, "•": 0x95, "–": 0x96, "—": 0x97, "˜": 0x98,
  "™": 0x99, "š": 0x9a, "›": 0x9b, "œ": 0x9c, "ž": 0x9e, "Ÿ": 0x9f,
};

/** Teks sebagai string heksadesimal. Aman untuk tanda kurung dan garis miring. */
function hexText(text: string): string {
  const bytes: number[] = [];
  for (const char of text) {
    const code = char.codePointAt(0) ?? 63;
    if (WIN_ANSI[char] !== undefined) bytes.push(WIN_ANSI[char]);
    else if (code <= 0xff) bytes.push(code);
    else bytes.push(0x3f);
  }
  return bytes.map((byte) => byte.toString(16).padStart(2, "0")).join("").toUpperCase();
}

let measureContext: CanvasRenderingContext2D | null = null;

function measure(text: string, font: FontKey, size: number): number {
  if (!measureContext) {
    measureContext = document.createElement("canvas").getContext("2d");
  }
  if (!measureContext) return text.length * size * 0.5;
  const family =
    font === "body" || font === "bold" || font === "italic"
      ? '"Times New Roman", Times, serif'
      : "Helvetica, Arial, sans-serif";
  measureContext.font = `${size}px ${family}`;
  return measureContext.measureText(text).width;
}

function wrap(text: string, font: FontKey, size: number, width: number): string[] {
  const words = text.split(/\s+/).filter(Boolean);
  if (words.length === 0) return [""];
  const lines: string[] = [];
  let current = "";
  for (const word of words) {
    const candidate = current ? `${current} ${word}` : word;
    if (current && measure(candidate, font, size) > width) {
      lines.push(current);
      current = word;
    } else {
      current = candidate;
    }
  }
  if (current) lines.push(current);
  return lines;
}

function blockStyle(kind: Block["kind"]): { font: FontKey; size: number; leading: number; gap: number } {
  switch (kind) {
    case "h1":
      return { font: "bold", size: 20, leading: 26, gap: 18 };
    case "h2":
      return { font: "bold", size: 16, leading: 22, gap: 14 };
    case "h3":
      return { font: "sansBold", size: 12, leading: 18, gap: 12 };
    case "quote":
      return { font: "italic", size: 11, leading: 17, gap: 12 };
    default:
      return { font: "body", size: 11, leading: 17, gap: 9 };
  }
}

function textLine(text: string, font: FontKey, size: number, x: number, y: number, color = 0): string {
  const gray = color.toFixed(3);
  return `BT ${gray} ${gray} ${gray} rg /${FONT_RESOURCES[font]} ${size} Tf 1 0 0 1 ${x.toFixed(2)} ${y.toFixed(2)} Tm <${hexText(text)}> Tj ET`;
}

function rule(y: number, color = 0.8): string {
  return `${color} ${color} ${color} RG 0.8 w ${MARGIN} ${y.toFixed(2)} m ${(PAGE_WIDTH - MARGIN).toFixed(2)} ${y.toFixed(2)} l S`;
}

function loadImage(source: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const element = new Image();
    element.onload = () => resolve(element);
    element.onerror = () => reject(new Error("Sampul tidak bisa dibaca."));
    element.src = source;
  });
}

async function asJpeg(cover: string): Promise<{ bytes: Uint8Array; width: number; height: number } | null> {
  const raw = imageFromDataUrl(cover);
  if (!raw) return null;
  // JPEG dipakai apa adanya: tanpa potong ulang, ukuran dan mutu tetap.
  if (raw.mime === "image/jpeg") {
    const image = await loadImage(cover);
    return { bytes: raw.bytes, width: image.naturalWidth, height: image.naturalHeight };
  }
  const image = await loadImage(cover);
  const canvas = document.createElement("canvas");
  canvas.width = image.naturalWidth;
  canvas.height = image.naturalHeight;
  const context = canvas.getContext("2d");
  if (!context) return null;
  context.fillStyle = "#ffffff";
  context.fillRect(0, 0, canvas.width, canvas.height);
  context.drawImage(image, 0, 0);
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.92));
  if (!blob) return null;
  const bytes = new Uint8Array(await blob.arrayBuffer());
  return { bytes, width: canvas.width, height: canvas.height };
}

export interface PdfInput {
  doc: Doc;
  bookTitle: string;
  author: string;
  cover?: string;
}

/** Susun PDF A4 dengan halaman sampul, judul, isi, dan nomor halaman. */
export async function buildPdf({ doc, bookTitle, author, cover }: PdfInput): Promise<Blob> {
  await document.fonts.ready;
  const pages: string[][] = [];
  const blocks = toBlocks(doc);
  const jpeg = cover ? await asJpeg(cover) : null;

  if (jpeg) {
    const scale = Math.min((CONTENT_WIDTH - 40) / jpeg.width, (PAGE_HEIGHT - MARGIN * 2) / jpeg.height);
    const width = jpeg.width * scale;
    const height = jpeg.height * scale;
    const x = (PAGE_WIDTH - width) / 2;
    const y = (PAGE_HEIGHT - height) / 2;
    pages.push([`q ${width.toFixed(2)} 0 0 ${height.toFixed(2)} ${x.toFixed(2)} ${y.toFixed(2)} cm /Im0 Do Q`]);
  }

  // Halaman judul.
  const titleLines = wrap(doc.title.trim() || "Tanpa judul", "bold", 26, CONTENT_WIDTH);
  const titlePage: string[] = [];
  let cursor = PAGE_HEIGHT - 220;
  titlePage.push(textLine(bookTitle.toUpperCase(), "sans", 9, MARGIN, cursor, 0.45));
  cursor -= 18;
  titlePage.push(rule(cursor, 0.75));
  cursor -= 46;
  for (const line of titleLines) {
    titlePage.push(textLine(line, "bold", 26, MARGIN, cursor));
    cursor -= 34;
  }
  cursor -= 14;
  if (author) {
    titlePage.push(textLine(author, "sans", 12, MARGIN, cursor, 0.3));
    cursor -= 24;
  }
  titlePage.push(
    textLine(
      `${formatDate(doc.updatedAt)} · ${countWords(doc.body).toLocaleString("id-ID")} kata`,
      "sans",
      9,
      MARGIN,
      cursor,
      0.5,
    ),
  );
  pages.push(titlePage);

  // Halaman isi.
  let content: string[] = [];
  let y = PAGE_HEIGHT - MARGIN;
  const bottom = MARGIN + 46;

  const newPage = () => {
    pages.push(content);
    content = [];
    y = PAGE_HEIGHT - MARGIN;
  };

  for (const block of blocks) {
    const style = blockStyle(block.kind);
    if (y - style.leading < bottom) newPage();
    y -= style.gap;
    const lines = wrap(block.text, style.font, style.size, CONTENT_WIDTH);
    for (const line of lines) {
      if (y - style.leading < bottom) newPage();
      const x = block.kind === "quote" ? MARGIN + 18 : MARGIN;
      if (block.kind === "quote") {
        content.push(`0.72 0.72 0.72 RG 2 w ${MARGIN} ${y - 2} m ${MARGIN} ${(y - style.leading).toFixed(2)} l S`);
      }
      content.push(textLine(line, style.font, style.size, x, y, block.kind === "quote" ? 0.3 : 0.1));
      y -= style.leading;
    }
  }
  pages.push(content);

  const total = pages.length;
  pages.forEach((commands, index) => {
    commands.push(rule(bottom - 18, 0.85));
    commands.push(
      textLine(`${index + 1} / ${total}`, "sans", 8.5, PAGE_WIDTH / 2 - 12, bottom - 32, 0.5),
    );
  });

  // Susun objek PDF.
  const firstPageObject = jpeg ? 9 : 8;
  const objects: Array<string | Uint8Array<ArrayBuffer>> = [];

  objects.push(`<< /Type /Catalog /Pages 2 0 R >>`);
  const kids = pages.map((_, index) => `${firstPageObject + index * 2} 0 R`).join(" ");
  objects.push(`<< /Type /Pages /Kids [${kids}] /Count ${pages.length} >>`);

  (Object.keys(FONTS) as FontKey[]).forEach((key) => {
    objects.push(
      `<< /Type /Font /Subtype /Type1 /BaseFont /${FONTS[key]} /Encoding /WinAnsiEncoding >>`,
    );
  });

  if (jpeg) {
    const header = new TextEncoder().encode(
      `<< /Type /XObject /Subtype /Image /Width ${jpeg.width} /Height ${jpeg.height} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.bytes.length} >>\nstream\n`,
    );
    const footer = new TextEncoder().encode("\nendstream");
    const body: Uint8Array<ArrayBuffer> = new Uint8Array(
      header.length + jpeg.bytes.length + footer.length,
    );
    body.set(header, 0);
    body.set(jpeg.bytes, header.length);
    body.set(footer, header.length + jpeg.bytes.length);
    objects.push(body);
  }

  pages.forEach((commands, index) => {
    const contentBytes = new TextEncoder().encode(commands.join("\n"));
    const resources = jpeg
      ? `/Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R /F4 6 0 R /F5 7 0 R >> /XObject << /Im0 8 0 R >>`
      : `/Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R /F4 6 0 R /F5 7 0 R >>`;
    objects.push(
      `<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${PAGE_WIDTH} ${PAGE_HEIGHT}] /Resources << ${resources} >> /Contents ${firstPageObject + index * 2 + 1} 0 R >>`,
    );
    const header = new TextEncoder().encode(`<< /Length ${contentBytes.length} >>\nstream\n`);
    const footer = new TextEncoder().encode("\nendstream");
    const stream: Uint8Array<ArrayBuffer> = new Uint8Array(
      header.length + contentBytes.length + footer.length,
    );
    stream.set(header, 0);
    stream.set(contentBytes, header.length);
    stream.set(footer, header.length + contentBytes.length);
    objects.push(stream);
  });

  const encoder = new TextEncoder();
  const parts: Uint8Array<ArrayBuffer>[] = [encoder.encode("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n")];
  const offsets: number[] = [];
  let position = parts[0].length;

  objects.forEach((body, index) => {
    const head = encoder.encode(`${index + 1} 0 obj\n`);
    const tail = encoder.encode("\nendobj\n");
    const bytes: Uint8Array<ArrayBuffer> =
      typeof body === "string" ? encoder.encode(body) : body;
    offsets.push(position);
    parts.push(head, bytes, tail);
    position += head.length + bytes.length + tail.length;
  });

  const xrefStart = position;
  let xref = `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
  for (const offset of offsets) {
    xref += `${String(offset).padStart(10, "0")} 00000 n \n`;
  }
  xref += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xrefStart}\n%%EOF\n`;
  parts.push(encoder.encode(xref));

  const fileSize = parts.reduce((sum, part) => sum + part.length, 0);
  const file: Uint8Array<ArrayBuffer> = new Uint8Array(fileSize);
  let position2 = 0;
  for (const part of parts) {
    file.set(part, position2);
    position2 += part.length;
  }
  return new Blob([file.buffer], { type: "application/pdf" });
}

export function pdfFileName(doc: Doc): string {
  return `${slugify(doc.title.trim() || "tanpa-judul")}.pdf`;
}
