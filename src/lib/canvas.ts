/** Tata letak teks di canvas untuk ekspor PDF dan gambar. */

import type { Run } from "./blocks";
import { parseBlocks } from "./blocks";
import { richToMarkdown } from "./richtext";
import type { StyleSpan } from "./types";

export interface ExportPalette {
  bg: string;
  ink: string;
  muted: string;
  accent: string;
  border: string;
}

export const PAPER_EXPORT: ExportPalette = {
  bg: "#F4EFE4",
  ink: "#241F18",
  muted: "#6F6455",
  accent: "#1F6B5A",
  border: "#D8CEBD",
};

export interface ExportSection {
  title: string;
  body: string;
  spans: StyleSpan[];
}

export interface ExportDocument {
  title: string;
  author: string;
  sections: ExportSection[];
  cover?: {
    image: string;
    cover: number;
    title: string;
    author: string;
  };
}

export interface FlowMetrics {
  title: number;
  author: number;
  section: number;
  h1: number;
  h2: number;
  h3: number;
  body: number;
  lineHeight: number;
  sectionBefore: number;
  sectionAfter: number;
  headingBefore: number;
  headingAfter: number;
  paragraphAfter: number;
  quoteIndent: number;
  bulletIndent: number;
  titleAfter: number;
  authorAfter: number;
}

export const PDF_METRICS: FlowMetrics = {
  title: 50,
  author: 21,
  section: 36,
  h1: 32,
  h2: 28,
  h3: 26,
  body: 24,
  lineHeight: 1.5,
  sectionBefore: 24,
  sectionAfter: 18,
  headingBefore: 26,
  headingAfter: 8,
  paragraphAfter: 16,
  quoteIndent: 34,
  bulletIndent: 0,
  titleAfter: 10,
  authorAfter: 44,
};

export const IMAGE_METRICS: FlowMetrics = {
  title: 52,
  author: 22,
  section: 40,
  h1: 36,
  h2: 33,
  h3: 31,
  body: 30,
  lineHeight: 1.55,
  sectionBefore: 28,
  sectionAfter: 20,
  headingBefore: 32,
  headingAfter: 12,
  paragraphAfter: 26,
  quoteIndent: 40,
  bulletIndent: 0,
  titleAfter: 12,
  authorAfter: 48,
};

export interface FlowBlock {
  kind: "title" | "author" | "section" | "text" | "rule";
  blockKind?: "h1" | "h2" | "h3" | "p" | "quote" | "bullet";
  lines: Run[][];
  size: number;
  lineHeight: number;
  before: number;
  after: number;
  indent: number;
  bold: boolean;
  italic: boolean;
  color: string;
}

export function fontString(size: number, fontFamily: string, bold: boolean, italic: boolean, code = false): string {
  if (code) return `${Math.round(size * 0.92)}px ui-monospace, "SFMono-Regular", Menlo, monospace`;
  return `${italic ? "italic " : ""}${bold ? "700 " : "400 "}${size}px ${fontFamily}`;
}

/** Bungkus run menjadi baris-baris yang muat di lebar tertentu. */
export function wrapRuns(
  ctx: CanvasRenderingContext2D,
  runs: Run[],
  maxWidth: number,
  size: number,
  fontFamily: string,
  forceBold = false,
  forceItalic = false,
): Run[][] {
  interface Token {
    text: string;
    run: Run;
    width: number;
  }
  const tokens: Token[] = [];
  for (const item of runs) {
    const bold = forceBold || item.bold;
    const italic = forceItalic || item.italic;
    const parts = item.text.match(/\s+|\S+/g) ?? [];
    for (const part of parts) {
      ctx.font = fontString(size, fontFamily, bold, italic, item.code);
      tokens.push({
        text: part,
        width: ctx.measureText(part).width,
        run: { ...item, bold, italic },
      });
    }
  }
  const lines: Run[][] = [];
  let current: Run[] = [];
  let width = 0;

  const pushLine = () => {
    while (current.length > 0 && !current[current.length - 1].text.trim()) current.pop();
    if (current.length > 0) lines.push(current);
    current = [];
    width = 0;
  };

  for (const token of tokens) {
    const isSpace = !token.text.trim();
    if (isSpace) {
      if (current.length === 0) continue;
      current.push({ ...token.run, text: token.text });
      width += token.width;
      continue;
    }
    if (width + token.width > maxWidth && current.length > 0) {
      pushLine();
    }
    if (token.width > maxWidth) {
      // Kata sangat panjang: potong per karakter.
      let chunk = "";
      ctx.font = fontString(size, fontFamily, token.run.bold, token.run.italic, token.run.code);
      for (const char of token.text) {
        if (width + ctx.measureText(chunk + char).width > maxWidth && chunk) {
          current.push({ ...token.run, text: chunk });
          pushLine();
          chunk = char;
        } else {
          chunk += char;
        }
      }
      if (chunk) {
        current.push({ ...token.run, text: chunk });
        width += ctx.measureText(chunk).width;
      }
      continue;
    }
    current.push({ ...token.run, text: token.text });
    width += token.width;
  }
  pushLine();
  return lines;
}

export function buildFlow(
  ctx: CanvasRenderingContext2D,
  doc: ExportDocument,
  contentWidth: number,
  fontFamily: string,
  palette: ExportPalette,
  metrics: FlowMetrics,
): FlowBlock[] {
  const blocks: FlowBlock[] = [];
  const hasCover = Boolean(doc.cover);
  const textFlow = (
    source: string,
    title: string,
    isFirst: boolean,
    onlySection: boolean,
  ) => {
    const repeated = onlySection && title === doc.title;
    if (!repeated && title.trim()) {
      blocks.push({
        kind: "section",
        lines: wrapRuns(ctx, [{ text: title.trim(), bold: false, italic: false, code: false }], contentWidth, metrics.section, fontFamily, true),
        size: metrics.section,
        lineHeight: 1.25,
        before: isFirst ? 0 : metrics.sectionBefore,
        after: metrics.sectionAfter,
        indent: 0,
        bold: true,
        italic: false,
        color: palette.ink,
      });
    }
    for (const block of parseBlocks(source)) {
      if (block.kind === "rule") {
        blocks.push({
          kind: "rule",
          lines: [],
          size: metrics.body,
          lineHeight: metrics.body * 1.2,
          before: 14,
          after: 14,
          indent: 0,
          bold: false,
          italic: false,
          color: palette.border,
        });
        continue;
      }
      if (block.kind === "h1" || block.kind === "h2" || block.kind === "h3") {
        const size = block.kind === "h1" ? metrics.h1 : block.kind === "h2" ? metrics.h2 : metrics.h3;
        blocks.push({
          kind: "text",
          blockKind: block.kind,
          lines: wrapRuns(ctx, block.runs, contentWidth, size, fontFamily, true),
          size,
          lineHeight: 1.28,
          before: metrics.headingBefore,
          after: metrics.headingAfter,
          indent: 0,
          bold: true,
          italic: false,
          color: palette.ink,
        });
        continue;
      }
      if (block.kind === "quote") {
        blocks.push({
          kind: "text",
          blockKind: "quote",
          lines: wrapRuns(ctx, block.runs, contentWidth - metrics.quoteIndent, metrics.body, fontFamily, false, true),
          size: metrics.body,
          lineHeight: metrics.lineHeight,
          before: 10,
          after: metrics.paragraphAfter,
          indent: metrics.quoteIndent,
          bold: false,
          italic: true,
          color: palette.muted,
        });
        continue;
      }
      if (block.kind === "bullet") {
        const runs: Run[] = [{ text: "•  ", bold: false, italic: false, code: false }, ...block.runs];
        blocks.push({
          kind: "text",
          blockKind: "bullet",
          lines: wrapRuns(ctx, runs, contentWidth - metrics.bulletIndent, metrics.body, fontFamily),
          size: metrics.body,
          lineHeight: metrics.lineHeight,
          before: 4,
          after: 10,
          indent: metrics.bulletIndent,
          bold: false,
          italic: false,
          color: palette.ink,
        });
        continue;
      }
      blocks.push({
        kind: "text",
        blockKind: "p",
        lines: wrapRuns(ctx, block.runs, contentWidth, metrics.body, fontFamily),
        size: metrics.body,
        lineHeight: metrics.lineHeight,
        before: 0,
        after: metrics.paragraphAfter,
        indent: 0,
        bold: false,
        italic: false,
        color: palette.ink,
      });
    }
  };

  if (!hasCover) {
    blocks.push({
      kind: "title",
      lines: wrapRuns(ctx, [{ text: doc.title.trim() || "Tanpa judul", bold: true, italic: false, code: false }], contentWidth, metrics.title, fontFamily, true),
      size: metrics.title,
      lineHeight: 1.18,
      before: 0,
      after: metrics.titleAfter,
      indent: 0,
      bold: true,
      italic: false,
      color: palette.ink,
    });
    if (doc.author.trim()) {
      blocks.push({
        kind: "author",
        lines: wrapRuns(ctx, [{ text: doc.author.trim(), bold: false, italic: false, code: false }], contentWidth, metrics.author, fontFamily),
        size: metrics.author,
        lineHeight: 1.3,
        before: 0,
        after: metrics.authorAfter,
        indent: 0,
        bold: false,
        italic: false,
        color: palette.muted,
      });
    }
  }
  const onlySection = doc.sections.length === 1;
  doc.sections.forEach((section, index) => {
    textFlow(
      richToMarkdown(section.body, section.spans),
      section.title,
      index === 0,
      onlySection,
    );
  });
  return blocks;
}

export function blockHeight(block: FlowBlock): number {
  if (block.kind === "rule") return block.before + 1 + block.after;
  const lineHeight = block.size * block.lineHeight;
  return block.before + block.lines.length * lineHeight + block.after;
}

/** Gambar satu blok teks pada canvas. Mengembalikan tinggi yang terpakai. */
export function drawFlowBlock(
  ctx: CanvasRenderingContext2D,
  block: FlowBlock,
  x: number,
  y: number,
  fontFamily: string,
): number {
  if (block.kind === "rule") {
    ctx.fillStyle = block.color;
    ctx.fillRect(x, y + block.before, ctx.canvas.width - x * 2, 1.5);
    return block.before + 1 + block.after;
  }
  const lineHeight = block.size * block.lineHeight;
  let cursor = y + block.before;
  for (const line of block.lines) {
    let cursorX = x + block.indent;
    if (block.blockKind === "quote") {
      ctx.fillStyle = paletteAccent(block.color);
      // Garis kutip tipis di kiri.
      ctx.fillRect(x, cursor + lineHeight * 0.08, 3, lineHeight * 0.84);
    }
    for (const run of line) {
      ctx.font = fontString(block.size, fontFamily, run.bold || block.bold, run.italic || block.italic, run.code);
      ctx.fillStyle = run.code ? "#1F6B5A" : block.color;
      ctx.textBaseline = "alphabetic";
      try {
        ctx.fillStyle = run.code ? "#1F6B5A" : block.color;
        ctx.fillText(run.text, cursorX, cursor + block.size * 0.86);
      } catch {
        // Teks dengan karakter tak didukung font digambar apa adanya; canvas memakai fallback.
      }
      cursorX += ctx.measureText(run.text).width;
    }
    cursor += lineHeight;
  }
  return block.before + block.lines.length * lineHeight + block.after;
}

function paletteAccent(fallback: string): string {
  return fallback === PAPER_EXPORT.ink ? PAPER_EXPORT.accent : fallback;
}

/** Pecah blok flow menjadi halaman dengan tinggi maksimum tertentu. */
export function paginateFlow(blocks: FlowBlock[], pageHeight: number): FlowBlock[][] {
  const pages: FlowBlock[][] = [];
  let current: FlowBlock[] = [];
  let used = 0;
  for (const block of blocks) {
    const height = blockHeight(block);
    if (current.length > 0 && used + height > pageHeight) {
      pages.push(current);
      current = [];
      used = 0;
      // Blok yang lebih tinggi dari satu halaman dipecah per baris.
      const lineHeight = block.size * block.lineHeight;
      if (height > pageHeight && block.lines.length > 1) {
        const perPage = Math.max(1, Math.floor((pageHeight - block.before) / lineHeight));
        let index = 0;
        while (index < block.lines.length) {
          const slice = block.lines.slice(index, index + perPage);
          const part: FlowBlock = {
            ...block,
            lines: slice,
            before: index === 0 ? block.before : 0,
            after: index + perPage >= block.lines.length ? block.after : 0,
          };
          pages.push([part]);
          index += perPage;
        }
        continue;
      }
    }
    current.push(block);
    used += height;
  }
  if (current.length > 0) pages.push(current);
  return pages;
}
