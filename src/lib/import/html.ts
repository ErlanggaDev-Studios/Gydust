/**
 * Pembaca HTML web: DOMParser browser, lalu ubah elemen blok (heading, paragraf,
 * kutipan, daftar, blok kode, garis) dan gaya sebaris (tebal, miring, kode) ke
 * baris bergaya. Bab dipecah pada heading teratas (h1, atau h2 bila tanpa h1).
 * Fungsi parse juga dipakai pembaca EPUB untuk tiap XHTML di dalam paket.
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

const IGNORED = new Set(["script", "style", "noscript", "template", "svg", "head", "meta", "link", "title"]);
const CONTAINERS = new Set([
  "html", "body", "div", "section", "article", "main", "header", "footer", "aside", "nav",
  "figure", "figcaption", "center", "details", "summary", "table", "thead", "tbody", "tfoot", "tr", "td", "th", "dl", "dt", "dd",
]);

export interface HtmlBlock {
  kind: "heading" | "para" | "quote" | "bullet" | "code" | "rule";
  level: number;
  runs: InlineRun[];
}

function mergeRuns(runs: InlineRun[]): InlineRun[] {
  const out: InlineRun[] = [];
  for (const run of runs) {
    if (!run.text) continue;
    const last = out[out.length - 1];
    if (last && !!last.bold === !!run.bold && !!last.italic === !!run.italic && !!last.code === !!run.code) {
      last.text += run.text;
    } else {
      out.push({ ...run });
    }
  }
  return out;
}

function inlineOf(nodes: ArrayLike<Node>, extra: { bold?: boolean; italic?: boolean; code?: boolean } = {}): InlineRun[] {
  const runs: InlineRun[] = [];
  const walk = (node: Node, flags: { bold?: boolean; italic?: boolean; code?: boolean }) => {
    if (node.nodeType === Node.TEXT_NODE) {
      const text = (node.textContent ?? "").replace(/\s+/g, " ");
      if (text) runs.push({ text, ...flags });
      return;
    }
    if (node.nodeType !== Node.ELEMENT_NODE) return;
    const el = node as Element;
    const tag = el.tagName.toLowerCase();
    if (IGNORED.has(tag)) return;
    if (tag === "br") {
      runs.push({ text: "\n", ...flags });
      return;
    }
    const next = {
      bold: flags.bold || tag === "strong" || tag === "b",
      italic: flags.italic || tag === "em" || tag === "i",
      code: flags.code || tag === "code" || tag === "kbd" || tag === "samp" || tag === "tt",
    };
    for (const child of Array.from(el.childNodes)) walk(child, next);
  };
  for (const node of Array.from(nodes as ArrayLike<Node>)) walk(node, extra);
  return runs;
}

/** Pecah potongan yang memuat baris baru dan rapikan spasi di tepi baris. */
function runsToLines(runs: InlineRun[]): InlineRun[][] {
  const lines: InlineRun[][] = [[]];
  for (const run of runs) {
    const parts = run.text.split("\n");
    parts.forEach((part, index) => {
      if (index > 0) lines.push([]);
      if (part) lines[lines.length - 1].push({ ...run, text: part });
    });
  }
  return lines
    .map((line) => {
      const copy = line.map((run) => ({ ...run }));
      while (copy.length > 0) {
        const first = copy[0];
        first.text = first.text.replace(/^ +/, "");
        if (first.text) break;
        copy.shift();
      }
      while (copy.length > 0) {
        const last = copy[copy.length - 1];
        last.text = last.text.replace(/ +$/, "");
        if (last.text) break;
        copy.pop();
      }
      return mergeRuns(copy);
    })
    .filter((line) => plainText(line).trim().length > 0);
}

function collectBlocks(root: ParentNode | Element, out: HtmlBlock[]): void {
  const children = Array.from(root.childNodes);
  for (const node of children) {
    if (node.nodeType === Node.TEXT_NODE) {
      const text = (node.textContent ?? "").replace(/\s+/g, " ");
      if (text.trim()) out.push({ kind: "para", level: 0, runs: [{ text: text.trim() }] });
      continue;
    }
    if (node.nodeType !== Node.ELEMENT_NODE) continue;
    const el = node as Element;
    const tag = el.tagName.toLowerCase();
    if (IGNORED.has(tag)) continue;
    if (/^h[1-6]$/.test(tag)) {
      const runs = mergeRuns(inlineOf(el.childNodes));
      if (plainText(runs).trim()) out.push({ kind: "heading", level: Number(tag[1]), runs });
      continue;
    }
    if (tag === "hr") {
      out.push({ kind: "rule", level: 0, runs: [] });
      continue;
    }
    if (tag === "pre") {
      for (const line of plainText(inlineOf(el.childNodes)).split("\n")) {
        if (line.trim()) out.push({ kind: "code", level: 0, runs: [{ text: line, code: true }] });
      }
      continue;
    }
    if (tag === "blockquote") {
      const inner: HtmlBlock[] = [];
      collectBlocks(el, inner);
      for (const block of inner) {
        if (block.kind === "heading" || block.kind === "rule") out.push(block);
        else if (block.kind === "code") out.push({ ...block, kind: "quote" });
        else for (const line of runsToLines(block.runs)) out.push({ kind: "quote", level: 0, runs: line });
      }
      continue;
    }
    if (tag === "ul" || tag === "ol") {
      for (const child of Array.from(el.children)) {
        if (child.tagName.toLowerCase() === "li") {
          for (const line of runsToLines(mergeRuns(inlineOf(child.childNodes)))) {
            out.push({ kind: "bullet", level: 0, runs: line });
          }
        } else {
          collectBlocks(child, out);
        }
      }
      continue;
    }
    if (tag === "p") {
      for (const line of runsToLines(mergeRuns(inlineOf(el.childNodes)))) {
        out.push({ kind: "para", level: 0, runs: line });
      }
      continue;
    }
    if (CONTAINERS.has(tag)) {
      collectBlocks(el, out);
      continue;
    }
    for (const line of runsToLines(mergeRuns(inlineOf([el])))) {
      out.push({ kind: "para", level: 0, runs: line });
    }
  }
}

export function htmlBlockToLine(block: HtmlBlock): ImportLine {
  if (block.kind === "rule") return plainLine("* * *");
  if (block.kind === "heading") return { style: "HEADING", runs: block.runs };
  if (block.kind === "quote") return { style: "QUOTE", runs: block.runs };
  if (block.kind === "bullet") return { style: "BULLET", runs: block.runs };
  return { runs: block.runs };
}

export interface ParsedHtml {
  title: string;
  author: string;
  blocks: HtmlBlock[];
}

/** Uraikan dokumen HTML menjadi judul, penulis, dan blok teks. */
export function parseHtmlDocument(html: string): ParsedHtml {
  const doc = new DOMParser().parseFromString(html, "text/html");
  const title = (doc.querySelector("title")?.textContent ?? "").replace(/\s+/g, " ").trim();
  let author = "";
  for (const meta of Array.from(doc.querySelectorAll("meta"))) {
    if ((meta.getAttribute("name") ?? "").toLowerCase() === "author") {
      author = (meta.getAttribute("content") ?? "").trim();
      break;
    }
  }
  const blocks: HtmlBlock[] = [];
  if (doc.body) collectBlocks(doc.body, blocks);
  return { title, author, blocks };
}

/** Pecah blok HTML menjadi bab pada heading teratas. */
export function htmlBlocksToRawChapters(blocks: HtmlBlock[], fallbackTitle: string): RawChapter[] {
  const headingLevels = blocks.filter((block) => block.kind === "heading").map((block) => block.level);
  const splitLevel = headingLevels.length > 0 ? Math.min(...headingLevels) : 0;
  const rawChapters: RawChapter[] = [];
  let current: RawChapter | null = null;
  for (const block of blocks) {
    if (block.kind === "heading" && block.level === splitLevel) {
      if (current) rawChapters.push(current);
      current = { title: plainText(block.runs).replace(/\s+/g, " ").trim(), lines: [] };
      continue;
    }
    if (!current) current = { title: splitLevel ? "Pembuka" : fallbackTitle, lines: [] };
    current.lines.push(htmlBlockToLine(block));
  }
  if (current) rawChapters.push(current);
  return rawChapters;
}

export function readHtmlText(
  html: string,
  fileName: string,
  fileBytes: number,
  fingerprint: string,
): ImportDraft {
  const parsed = parseHtmlDocument(html);
  const firstHeading = parsed.blocks.find((block) => block.kind === "heading");
  const fallbackTitle = titleFromFilename(fileName);
  const firstHeadingText = firstHeading ? plainText(firstHeading.runs).replace(/\s+/g, " ").trim() : "";
  const title = parsed.title || firstHeadingText || fallbackTitle;
  return makeDraft({
    format: "html",
    title,
    author: parsed.author,
    chapters: chaptersFromLines(htmlBlocksToRawChapters(parsed.blocks, title)),
    fileName,
    fileBytes,
    fingerprint,
    warnings: ["Gambar, tautan, dan warna di HTML tidak diimpor; hanya teks dan gayanya yang diambil."],
  });
}
