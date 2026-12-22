/**
 * Pembaca TXT: deteksi UTF-8/UTF-16/BOM, fallback Windows-1252, lalu pecah bab
 * dari baris berpola "BAB 1", "Chapter 1", "Bagian 2", "Prolog", "Epilog".
 */

import { makeDraft, titleFromFilename } from "./plain";
import { chaptersFromLines, plainLine, type ImportLine } from "./lines";
import type { ImportDraft } from "./types";

export function decodeText(bytes: Uint8Array): string {
  if (bytes.length >= 2 && bytes[0] === 0xff && bytes[1] === 0xfe) {
    return new TextDecoder("utf-16le").decode(bytes.subarray(2));
  }
  if (bytes.length >= 2 && bytes[0] === 0xfe && bytes[1] === 0xff) {
    return new TextDecoder("utf-16be").decode(bytes.subarray(2));
  }
  const withoutBom =
    bytes.length >= 3 && bytes[0] === 0xef && bytes[1] === 0xbb && bytes[2] === 0xbf
      ? bytes.subarray(3)
      : bytes;
  try {
    return new TextDecoder("utf-8", { fatal: true }).decode(withoutBom);
  } catch {
    // Banyak naskah lama memakai Windows-1252; jangan buang isinya.
    return new TextDecoder("windows-1252").decode(bytes);
  }
}

export function looksLikeHeading(line: string): string | null {
  const text = line.trim();
  if (!text || text.length > 80) return null;
  if (/^(BAB|BAGIAN|CHAPTER|PART)\s+([0-9]+|[IVXLCDM]+|[A-Za-z]+)\b/i.test(text)) return text;
  if (/^(PROLOG|EPILOG)\b/i.test(text)) return text;
  return null;
}

export function readTxtText(
  text: string,
  fileName: string,
  fileBytes: number,
  fingerprint: string,
): ImportDraft {
  const lines = text.replace(/\r\n?/g, "\n").split("\n").map((line) => line.replace(/[ \t]+$/, ""));
  const fallbackTitle = titleFromFilename(fileName);
  const sections: Array<{ title: string; lines: string[] }> = [];
  let current: { title: string; lines: string[] } | null = null;

  for (const line of lines) {
    const heading = looksLikeHeading(line);
    if (heading) {
      if (current) sections.push(current);
      current = { title: heading, lines: [] };
      continue;
    }
    if (!current) current = { title: "", lines: [] };
    // Rapatkan baris kosong berurutan jadi satu.
    if (!line.trim() && current.lines.length > 0 && current.lines[current.lines.length - 1] === "") continue;
    current.lines.push(line);
  }
  if (current) sections.push(current);

  const trimmed = sections
    .map((section) => {
      const body = [...section.lines];
      while (body.length > 0 && !body[0].trim()) body.shift();
      while (body.length > 0 && !body[body.length - 1].trim()) body.pop();
      return { title: section.title, lines: body };
    })
    .filter((section) => section.lines.length > 0);

  const raw = trimmed.map((section, index) => ({
    title: section.title || (trimmed.length === 1 ? fallbackTitle : `Bab ${index + 1}`),
    lines: section.lines.map((line): ImportLine => plainLine(line)),
  }));

  return makeDraft({
    format: "txt",
    title: fallbackTitle,
    author: "",
    chapters: chaptersFromLines(raw),
    fileName,
    fileBytes,
    fingerprint,
    warnings: trimmed.length <= 1 ? ["Tidak ada penanda bab; seluruh teks masuk satu bab."] : [],
  });
}
