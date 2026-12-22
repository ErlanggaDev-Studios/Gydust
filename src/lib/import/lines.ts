/**
 * Penyusun baris bergaya untuk pembaca impor web: beberapa baris berisi potongan
 * teks bergaya menjadi `Chapter.body` (teks murni) + `StyleSpan`.
 */

import { normalizeSpansForText } from "../richtext";
import type { StyleSpan } from "../types";
import type { ImportChapter } from "./types";

export type LineStyleName = "HEADING" | "QUOTE" | "BULLET";

export interface InlineRun {
  text: string;
  bold?: boolean;
  italic?: boolean;
  code?: boolean;
}

export interface ImportLine {
  style?: LineStyleName;
  runs: InlineRun[];
}

export function plainText(runs: InlineRun[]): string {
  return runs.map((run) => run.text).join("");
}

export function plainLine(text: string, style?: LineStyleName): ImportLine {
  return { style, runs: text ? [{ text }] : [] };
}

/** Ubah baris-baris berisi potongan bergaya menjadi teks bab + StyleSpan. */
export function assembleLines(lines: ImportLine[]): { body: string; spans: StyleSpan[] } {
  let body = "";
  const spans: StyleSpan[] = [];
  for (const line of lines) {
    const text = plainText(line.runs);
    if (!text.trim()) continue;
    if (body) body += "\n";
    const start = body.length;
    body += text;
    const end = body.length;
    if (line.style) spans.push({ start, end, style: line.style });
    let cursor = start;
    for (const run of line.runs) {
      const runEnd = cursor + run.text.length;
      if (run.code) spans.push({ start: cursor, end: runEnd, style: "CODE" });
      if (run.bold) spans.push({ start: cursor, end: runEnd, style: "BOLD" });
      if (run.italic) spans.push({ start: cursor, end: runEnd, style: "ITALIC" });
      cursor = runEnd;
    }
  }
  return { body, spans: normalizeSpansForText(spans, body) };
}

export interface RawChapter {
  title: string;
  lines: ImportLine[];
}

export function chaptersFromLines(chapters: RawChapter[]): ImportChapter[] {
  const result: ImportChapter[] = [];
  chapters.forEach((chapter, index) => {
    const { body, spans } = assembleLines(chapter.lines);
    if (!body.trim()) return;
    result.push({
      title: chapter.title.trim() || `Bab ${index + 1}`,
      body,
      spans,
    });
  });
  return result;
}
