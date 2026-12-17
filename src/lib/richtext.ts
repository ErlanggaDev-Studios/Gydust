/**
 * Penyunting teks kaya Libratamentum di web: teks murni + rentang gaya (StyleSpan).
 * Port langsung dari RichText.kt, MarkdownEditing.kt, dan MarkdownMigration.kt
 * supaya data dan perilakunya sama dengan Android 1.4.1.
 */

import type { RichStyle, StyleSpan } from "./types";

export const INLINE_STYLES: RichStyle[] = ["BOLD", "ITALIC", "CODE"];
export const LINE_STYLES: RichStyle[] = ["HEADING", "BULLET", "QUOTE"];
export const ALL_STYLES: RichStyle[] = ["BOLD", "ITALIC", "CODE", "HEADING", "BULLET", "QUOTE"];

export interface TextLine {
  start: number;
  end: number;
}

export interface ReplaceEdit {
  oldStart: number;
  oldEnd: number;
  newStart: number;
  newEnd: number;
}

export function isLineStyle(style: RichStyle): boolean {
  return style === "HEADING" || style === "BULLET" || style === "QUOTE";
}

export function isInlineStyle(style: RichStyle): boolean {
  return style === "BOLD" || style === "ITALIC" || style === "CODE";
}

export function linesOf(text: string): TextLine[] {
  const out: TextLine[] = [];
  let start = 0;
  for (;;) {
    const newline = text.indexOf("\n", start);
    if (newline === -1) {
      out.push({ start, end: text.length });
      return out;
    }
    out.push({ start, end: newline });
    start = newline + 1;
  }
}

export function lineContains(line: TextLine, offset: number): boolean {
  return offset >= line.start && offset <= line.end;
}

/** Potong rentang ke panjang teks, buang rentang kosong, gabung rentang sejenis. */
export function normalizeSpans(
  spans: StyleSpan[],
  length: number,
  newlines: number[] = [],
): StyleSpan[] {
  const clamped: StyleSpan[] = [];
  for (const span of spans) {
    const start = Math.max(0, Math.min(length, span.start));
    const end = Math.max(0, Math.min(length, span.end));
    if (end < start) continue;
    if (end === start && !isLineStyle(span.style)) continue;
    clamped.push({ start, end, style: span.style });
  }
  const newlineSet = new Set(newlines);
  const lineAt = (offset: number) => newlines.filter((value) => value < offset).length;
  const merged: StyleSpan[] = [];
  for (const style of ALL_STYLES) {
    const group = clamped.filter((span) => span.style === style).sort((a, b) => a.start - b.start);
    for (const span of group) {
      const last = merged[merged.length - 1];
      const join =
        last !== undefined &&
        last.style === style &&
        !isLineStyle(style) &&
        span.start <= last.end &&
        ((span.start === last.end && !newlineSet.has(last.end)) ||
          lineAt(last.end) === lineAt(span.start));
      if (join) {
        merged[merged.length - 1] = { ...last, end: Math.max(last.end, span.end) };
      } else {
        merged.push(span);
      }
    }
  }
  const order = (style: RichStyle) => ALL_STYLES.indexOf(style);
  return merged.sort((a, b) => a.start - b.start || order(a.style) - order(b.style));
}

export function normalizeSpansForText(spans: StyleSpan[], text: string): StyleSpan[] {
  const newlines: number[] = [];
  for (let i = 0; i < text.length; i += 1) if (text[i] === "\n") newlines.push(i);
  return normalizeSpans(spans, text.length, newlines);
}

export function lineStyleOf(spans: StyleSpan[], line: TextLine): RichStyle | null {
  const found = spans.find(
    (span) => isLineStyle(span.style) && span.start === line.start && span.end >= line.end,
  );
  return found ? found.style : null;
}

export function activeLineStyle(spans: StyleSpan[], text: string, selection: [number, number]): RichStyle | null {
  const caret = Math.max(0, Math.min(text.length, Math.min(selection[0], selection[1])));
  const line = linesOf(text).find((item) => lineContains(item, caret));
  return line ? lineStyleOf(spans, line) : null;
}

export function inlineStylesAt(spans: StyleSpan[], selection: [number, number]): Set<RichStyle> {
  const start = Math.min(selection[0], selection[1]);
  const end = Math.max(selection[0], selection[1]);
  const result = new Set<RichStyle>();
  for (const span of spans) {
    if (!isInlineStyle(span.style)) continue;
    const hit =
      start === end ? span.start <= start && start <= span.end : span.start < end && span.end > start;
    if (hit) result.add(span.style);
  }
  return result;
}

/** Sesuaikan rentang setelah teks berubah (port spansAfterEdit). */
export function spansAfterEdit(
  oldText: string,
  newText: string,
  spans: StyleSpan[],
  styles: Set<RichStyle>,
): StyleSpan[] {
  if (oldText === newText) return normalizeSpansForText(spans, newText);

  const limit = Math.min(oldText.length, newText.length);
  let prefix = 0;
  while (prefix < limit && oldText[prefix] === newText[prefix]) prefix += 1;
  let suffix = 0;
  while (
    suffix < limit - prefix &&
    oldText[oldText.length - 1 - suffix] === newText[newText.length - 1 - suffix]
  ) {
    suffix += 1;
  }
  const oldEnd = oldText.length - suffix;
  const changeNewEnd = newText.length - suffix;
  const delta = newText.length - oldText.length;
  const oldLines = linesOf(oldText);
  const newLines = linesOf(newText);
  const inserted = changeNewEnd > prefix;
  const caret = changeNewEnd;
  const editedLine =
    inserted && newText[caret - 1] === "\n"
      ? [...newLines].reverse().find((line) => caret >= line.start && caret <= line.end)
      : [...newLines].reverse().find((line) => prefix >= line.start && prefix <= line.end);

  const mapStart = (offset: number): number => {
    if (offset < prefix) return offset;
    if (offset >= oldEnd) return offset + delta;
    return prefix;
  };

  const result: StyleSpan[] = [];
  for (const span of spans) {
    if (isLineStyle(span.style)) {
      const line = oldLines.find((item) => span.start >= item.start && span.start <= item.end);
      if (!line) continue;
      const lineEnd = line.end < oldText.length ? line.end + 1 : line.end;
      const deleted =
        line.start === prefix && line.start < line.end && lineEnd <= oldEnd && line.start >= prefix;
      if (deleted) continue;
      const anchor = mapStart(line.start);
      const moved = newLines.find((item) => anchor >= item.start && anchor <= item.end);
      if (!moved) continue;
      const grown =
        inserted && line.start === prefix
          ? Math.max(moved.end, moved.start + Math.max(0, changeNewEnd - prefix))
          : moved.end;
      result.push({
        start: moved.start,
        end: Math.max(moved.start, Math.min(moved.end, grown)),
        style: span.style,
      });
    } else {
      const start = mapStart(span.start);
      let end: number;
      if (span.end <= prefix) end = span.end;
      else if (span.end >= oldEnd) end = span.end + delta;
      else end = changeNewEnd;
      if (end > start) result.push({ start, end, style: span.style });
    }
  }

  if (inserted) {
    const line = editedLine;
    const block = line
      ? result.find(
          (span) =>
            isLineStyle(span.style) && span.start <= line.start && span.end >= line.end,
        )
      : undefined;
    for (const style of styles) {
      if (!isInlineStyle(style)) continue;
      if (block && line) {
        const has = result.some(
          (span) => span.style === style && span.start <= line.start && span.end >= line.end,
        );
        if (!has) result.push({ start: line.start, end: line.end, style });
      } else {
        const start = Math.max(prefix, line ? line.start : 0);
        const end = Math.min(changeNewEnd, line ? line.end : newText.length);
        if (end > start) result.push({ start, end, style });
      }
    }
  }
  return normalizeSpansForText(result, newText);
}

/** Sesuaikan rentang setelah beberapa bagian teks diganti sekaligus. */
export function spansAfterReplace(
  oldText: string,
  newText: string,
  spans: StyleSpan[],
  edits: ReplaceEdit[],
): StyleSpan[] {
  if (edits.length === 0) return normalizeSpansForText(spans, newText);
  const oldLines = linesOf(oldText);
  const newLines = linesOf(newText);
  const sorted = [...edits].sort((a, b) => a.oldStart - b.oldStart);

  const map = (offset: number): number => {
    let shift = 0;
    for (const edit of sorted) {
      if (offset >= edit.oldEnd) {
        shift = edit.newEnd - edit.oldEnd;
      } else if (offset <= edit.oldStart) {
        break;
      } else {
        const room = edit.newEnd - edit.newStart;
        const keep = Math.max(0, Math.min(room, offset - edit.oldStart));
        return Math.max(0, Math.min(newText.length, edit.newStart + keep));
      }
    }
    return Math.max(0, Math.min(newText.length, offset + shift));
  };

  const result: StyleSpan[] = [];
  for (const span of spans) {
    if (isLineStyle(span.style)) {
      for (const line of oldLines) {
        if (span.start > line.start || span.end < line.end) continue;
        const anchor = map(line.start);
        const moved = newLines.find((item) => anchor >= item.start && anchor <= item.end);
        if (!moved) continue;
        result.push({ start: moved.start, end: moved.end, style: span.style });
      }
    } else {
      const start = map(span.start);
      const end = map(span.end);
      if (end > start) result.push({ start, end, style: span.style });
    }
  }
  return normalizeSpansForText(result, newText);
}

export function toggleInlineStyle(
  spans: StyleSpan[],
  text: string,
  selection: [number, number],
  style: RichStyle,
): StyleSpan[] {
  if (!isInlineStyle(style)) return spans;
  const start = Math.max(0, Math.min(text.length, Math.min(selection[0], selection[1])));
  const end = Math.max(0, Math.min(text.length, Math.max(selection[0], selection[1])));
  if (start === end) return spans;
  const covering = spans.filter((span) => span.style === style && span.start < end && span.end > start);
  const alreadyOn = covering.some((span) => span.start <= start && span.end >= end);
  if (!alreadyOn) return normalizeSpansForText([...spans, { start, end, style }], text);
  const result: StyleSpan[] = [];
  for (const span of spans) {
    if (span.style !== style || span.end <= start || span.start >= end) {
      result.push(span);
      continue;
    }
    if (span.start < start) result.push({ ...span, end: start });
    if (span.end > end) result.push({ ...span, start: end });
  }
  return normalizeSpansForText(result, text);
}

export function toggleLineStyle(
  spans: StyleSpan[],
  text: string,
  selection: [number, number],
  style: RichStyle,
): StyleSpan[] {
  if (!isLineStyle(style)) return spans;
  const start = Math.max(0, Math.min(text.length, Math.min(selection[0], selection[1])));
  const end = Math.max(0, Math.min(text.length, Math.max(selection[0], selection[1])));
  const targets = linesOf(text).filter((line) =>
    start === end ? lineContains(line, start) : line.start < end && line.end >= start,
  );
  if (targets.length === 0) return spans;
  const allOn = targets.every((line) => lineStyleOf(spans, line) === style);
  const cleared = spans.filter(
    (span) =>
      !(
        isLineStyle(span.style) &&
        targets.some((line) => span.start <= line.start && span.end >= line.end)
      ),
  );
  if (allOn) return normalizeSpansForText(cleared, text);
  const added = targets.map((line) => ({ start: line.start, end: line.end, style }));
  return normalizeSpansForText([...cleared, ...added], text);
}

/* ---------- Markdown lama -> teks murni + rentang gaya ---------- */

type InlineFormat = "BOLD" | "ITALIC" | "CODE";
type BlockKind = "NONE" | "H1" | "H2" | "H3" | "BULLET" | "ORDERED" | "QUOTE" | "RULE";

interface InlineSpan {
  format: InlineFormat;
  openStart: number;
  openEnd: number;
  closeStart: number;
  closeEnd: number;
}

interface BlockLine {
  kind: BlockKind;
  lineStart: number;
  lineEnd: number;
  prefixEnd: number;
}

function findClosing(source: string, token: string, from: number): number {
  let i = from;
  while (i < source.length) {
    if (source[i] === "\n") return -1;
    if (source[i] === "\\") {
      i += 2;
      continue;
    }
    if (token === "*" && source.startsWith("**", i)) {
      i += 2;
      continue;
    }
    if (source.startsWith(token, i)) return i;
    i += 1;
  }
  return -1;
}

function parseInlineSpans(source: string): InlineSpan[] {
  const spans: InlineSpan[] = [];
  let i = 0;
  while (i < source.length) {
    const c = source[i];
    if (c === "\\") {
      i += 2;
    } else if (source.startsWith("**", i)) {
      const end = findClosing(source, "**", i + 2);
      if (end >= i + 2) {
        spans.push({ format: "BOLD", openStart: i, openEnd: i + 2, closeStart: end, closeEnd: end + 2 });
        i = end + 2;
      } else {
        i += 2;
      }
    } else if (c === "*") {
      const end = findClosing(source, "*", i + 1);
      if (end > i + 1) {
        spans.push({ format: "ITALIC", openStart: i, openEnd: i + 1, closeStart: end, closeEnd: end + 1 });
        i = end + 1;
      } else {
        i += 1;
      }
    } else if (c === "`") {
      const end = findClosing(source, "`", i + 1);
      if (end > i + 1) {
        spans.push({ format: "CODE", openStart: i, openEnd: i + 1, closeStart: end, closeEnd: end + 1 });
        i = end + 1;
      } else {
        i += 1;
      }
    } else {
      i += 1;
    }
  }
  return spans;
}

const ORDERED_PREFIX = /^\d{1,3}\. /;

function parseBlockLines(source: string): BlockLine[] {
  const lines: BlockLine[] = [];
  let start = 0;
  for (;;) {
    const newline = source.indexOf("\n", start);
    const end = newline === -1 ? source.length : newline;
    const line = source.slice(start, end);
    const ordered = ORDERED_PREFIX.exec(line);
    let block: BlockLine;
    if (line.startsWith("### ")) block = { kind: "H3", lineStart: start, lineEnd: end, prefixEnd: start + 4 };
    else if (line.startsWith("## ")) block = { kind: "H2", lineStart: start, lineEnd: end, prefixEnd: start + 3 };
    else if (line.startsWith("# ")) block = { kind: "H1", lineStart: start, lineEnd: end, prefixEnd: start + 2 };
    else if (line.startsWith("> ")) block = { kind: "QUOTE", lineStart: start, lineEnd: end, prefixEnd: start + 2 };
    else if (line.startsWith("- ") || line.startsWith("* "))
      block = { kind: "BULLET", lineStart: start, lineEnd: end, prefixEnd: start + 2 };
    else if (ordered) block = { kind: "ORDERED", lineStart: start, lineEnd: end, prefixEnd: start + ordered[0].length };
    else if (line.trim() === "---" || line.trim() === "***")
      block = { kind: "RULE", lineStart: start, lineEnd: end, prefixEnd: start };
    else block = { kind: "NONE", lineStart: start, lineEnd: end, prefixEnd: start };
    lines.push(block);
    if (newline === -1) break;
    start = newline + 1;
  }
  return lines;
}

/** Ubah naskah Markdown lama menjadi teks murni + rentang gaya. */
export function markdownToRich(body: string): { text: string; spans: StyleSpan[] } {
  const inlineSpans = parseInlineSpans(body);
  const blocks = parseBlockLines(body);
  const length = body.length;
  const hidden = new Array<boolean>(length).fill(false);
  const hide = (from: number, to: number) => {
    for (let i = Math.max(0, from); i < Math.min(to, length); i += 1) hidden[i] = true;
  };
  for (const block of blocks) {
    if (block.kind === "H1" || block.kind === "H2" || block.kind === "H3" || block.kind === "QUOTE" || block.kind === "BULLET") {
      hide(block.lineStart, block.prefixEnd);
    }
  }
  for (const span of inlineSpans) {
    hide(span.openStart, span.openEnd);
    hide(span.closeStart, span.closeEnd);
  }
  const plain: string[] = [];
  const offsetMap = new Array<number>(length + 1).fill(0);
  for (let i = 0; i < length; i += 1) {
    offsetMap[i] = plain.length;
    if (!hidden[i]) plain.push(body[i]);
  }
  offsetMap[length] = plain.length;
  const text = plain.join("");
  const spans: StyleSpan[] = [];
  for (const span of inlineSpans) {
    const start = offsetMap[span.openEnd];
    const end = offsetMap[span.closeStart];
    if (end > start) spans.push({ start, end, style: span.format });
  }
  for (const block of blocks) {
    let style: RichStyle | null = null;
    if (block.kind === "H1" || block.kind === "H2" || block.kind === "H3") style = "HEADING";
    else if (block.kind === "BULLET") style = "BULLET";
    else if (block.kind === "QUOTE") style = "QUOTE";
    if (!style) continue;
    spans.push({ start: offsetMap[block.prefixEnd], end: offsetMap[block.lineEnd], style });
  }
  return { text, spans: normalizeSpansForText(spans, text) };
}

/** Ubah teks murni + rentang gaya menjadi Markdown untuk mesin ekspor. */
export function richToMarkdown(body: string, spans: StyleSpan[]): string {
  const safe = normalizeSpansForText(spans, body);
  const has = (style: RichStyle, offset: number) =>
    safe.some((span) => span.style === style && span.start <= offset && offset < span.end);
  return linesOf(body)
    .map((line) => {
      const lineStyle = lineStyleOf(safe, line);
      const prefix =
        lineStyle === "HEADING" ? "## " : lineStyle === "BULLET" ? "- " : lineStyle === "QUOTE" ? "> " : "";
      let text = "";
      let index = line.start;
      while (index < line.end) {
        const bold = has("BOLD", index);
        const italic = has("ITALIC", index);
        const code = has("CODE", index);
        let next = index;
        while (
          next < line.end &&
          has("BOLD", next) === bold &&
          has("ITALIC", next) === italic &&
          has("CODE", next) === code
        ) {
          next += 1;
        }
        const chunk = body.slice(index, next);
        if (code) text += `\`${chunk}\``;
        else if (bold && italic) text += `***${chunk}***`;
        else if (bold) text += `**${chunk}**`;
        else if (italic) text += `*${chunk}*`;
        else text += chunk;
        index = next;
      }
      return prefix + text;
    })
    .join("\n");
}
