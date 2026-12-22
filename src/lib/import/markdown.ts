/**
 * Pembaca Markdown: front matter sederhana (title/author), heading ATX sebagai
 * bab dan subheading sebagai HEADING, tebal/miring/kode inline, kutipan, daftar,
 * blok kode, dan pemisah (`---`/`***`) menjadi baris `* * *`.
 */

import { makeDraft, titleFromFilename } from "./plain";
import {
  chaptersFromLines,
  plainLine,
  plainText,
  type ImportLine,
  type InlineRun,
  type RawChapter,
} from "./lines";
import type { ImportDraft } from "./types";

export function parseMarkdownInline(source: string): InlineRun[] {
  const runs: InlineRun[] = [];
  let bold = false;
  let italic = false;
  let code = false;
  let buffer = "";
  const flush = () => {
    if (buffer) {
      runs.push({ text: buffer, bold, italic, code });
      buffer = "";
    }
  };
  let i = 0;
  while (i < source.length) {
    const char = source[i];
    if (char === "\\" && i + 1 < source.length) {
      buffer += source[i + 1];
      i += 2;
      continue;
    }
    if (char === "`") {
      flush();
      code = !code;
      i += 1;
      continue;
    }
    if (!code) {
      if (source.startsWith("***", i) || source.startsWith("___", i)) {
        flush();
        bold = !bold;
        italic = !italic;
        i += 3;
        continue;
      }
      if (source.startsWith("**", i) || source.startsWith("__", i)) {
        flush();
        bold = !bold;
        i += 2;
        continue;
      }
      if (char === "*" || char === "_") {
        const insideWord =
          char === "_" &&
          i > 0 &&
          i + 1 < source.length &&
          /[\p{L}\p{N}]/u.test(source[i - 1]) &&
          /[\p{L}\p{N}]/u.test(source[i + 1]);
        if (!insideWord) {
          flush();
          italic = !italic;
          i += 1;
          continue;
        }
      }
      if (char === "!" && source[i + 1] === "[") {
        const match = /^!\[([^\]]*)\]\([^)]*\)/.exec(source.slice(i));
        if (match) {
          buffer += match[1];
          i += match[0].length;
          continue;
        }
      }
      if (char === "[") {
        const match = /^\[([^\]]*)\]\([^)]*\)/.exec(source.slice(i));
        if (match) {
          buffer += match[1];
          i += match[0].length;
          continue;
        }
      }
    }
    buffer += char;
    i += 1;
  }
  flush();
  return runs.length > 0 ? runs : [{ text: "" }];
}

type MdKind = "heading" | "para" | "quote" | "bullet" | "rule" | "code";

interface MdBlock {
  kind: MdKind;
  level: number;
  text: string;
}

function parseMarkdownBlocks(source: string): MdBlock[] {
  const lines = source.replace(/\r\n?/g, "\n").split("\n");
  const blocks: MdBlock[] = [];
  let fenced = false;
  for (const raw of lines) {
    const line = raw.replace(/[ \t]+$/, "");
    if (/^\s*(```|~~~)/.test(line)) {
      fenced = !fenced;
      continue;
    }
    if (fenced) {
      if (line.trim()) blocks.push({ kind: "code", level: 0, text: line });
      continue;
    }
    const trimmed = line.trim();
    if (!trimmed) continue;
    if (/^(-{3,}|\*{3,}|_{3,})$/.test(trimmed)) {
      blocks.push({ kind: "rule", level: 0, text: "" });
      continue;
    }
    const heading = /^(#{1,6})\s+(.*?)\s*#*\s*$/.exec(trimmed);
    if (heading) {
      blocks.push({ kind: "heading", level: heading[1].length, text: heading[2] });
      continue;
    }
    if (/^>\s?/.test(trimmed)) {
      blocks.push({ kind: "quote", level: 0, text: trimmed.replace(/^>\s?/, "") });
      continue;
    }
    if (/^[-*+]\s+/.test(trimmed)) {
      blocks.push({ kind: "bullet", level: 0, text: trimmed.replace(/^[-*+]\s+/, "") });
      continue;
    }
    if (/^\d{1,3}[.)]\s+/.test(trimmed)) {
      blocks.push({ kind: "bullet", level: 0, text: trimmed.replace(/^\d{1,3}[.)]\s+/, "") });
      continue;
    }
    if (trimmed.startsWith("|") && /^\|?[\s:|-]+\|?$/.test(trimmed)) continue; // garis tabel
    blocks.push({ kind: "para", level: 0, text: trimmed });
  }
  return blocks;
}

function blockToLine(block: MdBlock): ImportLine {
  if (block.kind === "rule") return plainLine("* * *");
  if (block.kind === "code") return { runs: [{ text: block.text, code: true }] };
  if (block.kind === "heading") return { style: "HEADING", runs: parseMarkdownInline(block.text) };
  if (block.kind === "quote") return { style: "QUOTE", runs: parseMarkdownInline(block.text) };
  if (block.kind === "bullet") return { style: "BULLET", runs: parseMarkdownInline(block.text) };
  return { runs: parseMarkdownInline(block.text) };
}

export function readMarkdownText(
  source: string,
  fileName: string,
  fileBytes: number,
  fingerprint: string,
): ImportDraft {
  let text = source.replace(/\r\n?/g, "\n");
  let metaTitle = "";
  let metaAuthor = "";
  if (text.startsWith("---\n")) {
    const end = text.indexOf("\n---", 4);
    if (end > 0) {
      const front = text.slice(4, end);
      for (const line of front.split("\n")) {
        const match = /^(title|author|judul|penulis)\s*:\s*(.+)$/i.exec(line.trim());
        if (!match) continue;
        const value = match[2].trim().replace(/^["']|["']$/g, "");
        if (/^(title|judul)$/i.test(match[1])) metaTitle = value;
        else metaAuthor = value;
      }
      text = text.slice(end + 4).replace(/^\n+/, "");
    }
  }

  const blocks = parseMarkdownBlocks(text);
  const headingLevels = blocks.filter((block) => block.kind === "heading").map((block) => block.level);
  const splitLevel = headingLevels.length > 0 ? Math.min(...headingLevels) : 0;
  const title = metaTitle || titleFromFilename(fileName);
  const rawChapters: RawChapter[] = [];
  let current: RawChapter | null = null;

  for (const block of blocks) {
    if (block.kind === "heading" && block.level === splitLevel) {
      if (current) rawChapters.push(current);
      current = { title: plainText(parseMarkdownInline(block.text)), lines: [] };
      continue;
    }
    if (!current) current = { title: splitLevel ? "Pembuka" : title, lines: [] };
    current.lines.push(blockToLine(block));
  }
  if (current) rawChapters.push(current);

  const chapters = chaptersFromLines(rawChapters);

  return makeDraft({
    format: "markdown",
    title,
    author: metaAuthor,
    chapters,
    fileName,
    fileBytes,
    fingerprint,
    warnings: ["Tabel dan gambar di dalam Markdown tidak diimpor; hanya teks dan gayanya yang diambil."],
  });
}
