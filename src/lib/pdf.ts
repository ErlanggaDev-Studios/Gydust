/**
 * Ekspor PDF A4: setiap halaman digambar di canvas dengan huruf pilihan
 * (font bawaan atau font milik pengguna), lalu dikemas sebagai PDF tanpa
 * pustaka luar. Halaman sampul penuh tanpa nomor, halaman isi bernomor.
 */

import {
  PAPER_EXPORT,
  PDF_METRICS,
  buildFlow,
  drawFlowBlock,
  paginateFlow,
} from "./canvas";
import type { ExportDocument } from "./canvas";
import { coverPalette, drawCover, jpegFromDataUrl, loadImage } from "./covers";
import { loadExportFontCss } from "./fonts";

const PAGE_W = 595.28;
const PAGE_H = 841.89;
const RENDER_W = 1240;
const RENDER_H = 1754;
const MARGIN = 112;
const FOOTER = 72;
const CONTENT_WIDTH = RENDER_W - MARGIN * 2;
const CONTENT_HEIGHT = RENDER_H - MARGIN - FOOTER - 40;

async function canvasToJpeg(canvas: HTMLCanvasElement): Promise<Uint8Array<ArrayBuffer>> {
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.9));
  if (!blob) throw new Error("Halaman PDF tidak bisa digambar.");
  const buffer = await blob.arrayBuffer();
  const bytes = new Uint8Array(buffer.byteLength);
  bytes.set(new Uint8Array(buffer));
  return bytes;
}

/** Susun PDF dari daftar halaman JPEG. */
function assemblePdf(pages: Uint8Array<ArrayBuffer>[]): Blob {
  if (pages.length === 0) throw new Error("Tidak ada halaman untuk diekspor.");
  const encoder = new TextEncoder();
  const objects: Array<string | Uint8Array<ArrayBuffer>> = [];
  objects.push("<< /Type /Catalog /Pages 2 0 R >>");
  const kids = pages.map((_, index) => `${3 + index * 3} 0 R`).join(" ");
  objects.push(`<< /Type /Pages /Kids [${kids}] /Count ${pages.length} >>`);
  pages.forEach((jpeg, index) => {
    const pageObj = 3 + index * 3;
    const contentObj = pageObj + 1;
    const imageObj = pageObj + 2;
    objects.push(
      `<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${PAGE_W} ${PAGE_H}] /Resources << /XObject << /Im0 ${imageObj} 0 R >> >> /Contents ${contentObj} 0 R >>`,
    );
    const content = `q ${PAGE_W} 0 0 ${PAGE_H} 0 0 cm /Im0 Do Q`;
    const contentBytes = encoder.encode(content);
    const head = encoder.encode(`<< /Length ${contentBytes.length} >>\nstream\n`);
    const tail = encoder.encode("\nendstream");
    const stream = new Uint8Array(head.length + contentBytes.length + tail.length);
    stream.set(head, 0);
    stream.set(contentBytes, head.length);
    stream.set(tail, head.length + contentBytes.length);
    objects.push(stream);
    const imageHead = encoder.encode(
      `<< /Type /XObject /Subtype /Image /Width ${RENDER_W} /Height ${RENDER_H} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.length} >>\nstream\n`,
    );
    const imageTail = encoder.encode("\nendstream");
    const imageStream = new Uint8Array(imageHead.length + jpeg.length + imageTail.length);
    imageStream.set(imageHead, 0);
    imageStream.set(jpeg, imageHead.length);
    imageStream.set(imageTail, imageHead.length + jpeg.length);
    objects.push(imageStream);
  });

  const parts: Uint8Array<ArrayBuffer>[] = [encoder.encode("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n")];
  const offsets: number[] = [];
  let position = parts[0].length;
  objects.forEach((body, index) => {
    const head = encoder.encode(`${index + 1} 0 obj\n`);
    const tail = encoder.encode("\nendobj\n");
    const bytes = typeof body === "string" ? encoder.encode(body) : body;
    offsets.push(position);
    parts.push(head, bytes, tail);
    position += head.length + bytes.length + tail.length;
  });
  let xref = `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
  for (const offset of offsets) xref += `${String(offset).padStart(10, "0")} 00000 n \n`;
  xref += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${position}\n%%EOF\n`;
  parts.push(encoder.encode(xref));

  const total = parts.reduce((sum, part) => sum + part.length, 0);
  const file: Uint8Array<ArrayBuffer> = new Uint8Array(total);
  let cursor = 0;
  for (const part of parts) {
    file.set(part, cursor);
    cursor += part.length;
  }
  return new Blob([file.buffer], { type: "application/pdf" });
}

export async function buildPdf(doc: ExportDocument, fontKey: string): Promise<Blob> {
  await document.fonts.ready;
  const fontFamily = await loadExportFontCss(fontKey);
  const palette = PAPER_EXPORT;
  const pages: Uint8Array<ArrayBuffer>[] = [];

  const footer = (ctx: CanvasRenderingContext2D, label: string) => {
    ctx.fillStyle = palette.muted;
    ctx.textAlign = "center";
    ctx.textBaseline = "alphabetic";
    ctx.font = `400 18px system-ui, sans-serif`;
    ctx.fillText(label, RENDER_W / 2, RENDER_H - 52);
    ctx.textAlign = "left";
  };

  let pageNo = 0;

  if (doc.cover) {
    pageNo += 1;
    const canvas = document.createElement("canvas");
    canvas.width = RENDER_W;
    canvas.height = RENDER_H;
    const ctx = canvas.getContext("2d");
    if (!ctx) throw new Error("Peramban ini tidak bisa menggambar PDF.");
    ctx.fillStyle = palette.bg;
    ctx.fillRect(0, 0, RENDER_W, RENDER_H);
    const image = doc.cover.image ? await loadImage(doc.cover.image) : null;
    drawCover(
      ctx,
      0,
      0,
      RENDER_W,
      RENDER_H,
      {
        image: doc.cover.image,
        palette: coverPalette(doc.cover.cover),
        title: doc.cover.title,
        author: doc.cover.author,
      },
      image,
    );
    pages.push(await canvasToJpeg(canvas));
  }

  const measureCanvas = document.createElement("canvas");
  measureCanvas.width = 16;
  measureCanvas.height = 16;
  const measureCtx = measureCanvas.getContext("2d");
  if (!measureCtx) throw new Error("Peramban ini tidak bisa menggambar PDF.");
  const flow = buildFlow(measureCtx, doc, CONTENT_WIDTH, fontFamily, palette, PDF_METRICS);
  const chunks = paginateFlow(flow, CONTENT_HEIGHT);

  for (const chunk of chunks) {
    pageNo += 1;
    const canvas = document.createElement("canvas");
    canvas.width = RENDER_W;
    canvas.height = RENDER_H;
    const ctx = canvas.getContext("2d");
    if (!ctx) throw new Error("Peramban ini tidak bisa menggambar PDF.");
    ctx.fillStyle = palette.bg;
    ctx.fillRect(0, 0, RENDER_W, RENDER_H);
    let y = MARGIN;
    for (const block of chunk) {
      y += drawFlowBlock(ctx, block, MARGIN, y, fontFamily);
    }
    footer(ctx, String(pageNo));
    pages.push(await canvasToJpeg(canvas));
  }

  return assemblePdf(pages);
}

export async function coverForDoc(doc: ExportDocument): Promise<Uint8Array<ArrayBuffer> | null> {
  if (!doc.cover || !doc.cover.image) return null;
  const jpeg = await jpegFromDataUrl(doc.cover.image, 600);
  return jpeg ? jpeg.bytes : null;
}
