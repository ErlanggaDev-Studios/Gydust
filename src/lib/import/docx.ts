/**
 * Pembaca DOCX web: buka paket ZIP, baca word/document.xml + styles.xml +
 * docProps/core.xml, lalu ubah paragraf, heading, butir, dan gaya sebaris
 * (tebal, miring, kode) menjadi baris bergaya. Sampul diambil dari thumbnail
 * dokumen bila ada. Tabel dan gambar di dalam isi tidak diimpor.
 */

import { makeDraft, titleFromFilename } from "./plain";
import { chaptersFromLines, plainText, type InlineRun, type RawChapter, type ImportLine } from "./lines";
import { coverDataUrl, mimeFromName, readImportZip, zipEntry } from "./package";
import { ImportError, type ImportDraft } from "./types";

const decoder = new TextDecoder();

function childByName(parent: Element, local: string): Element | null {
  for (const child of Array.from(parent.children)) {
    if (child.localName === local) return child;
  }
  return null;
}

function attr(element: Element, local: string): string | null {
  for (const name of [local, `w:${local}`]) {
    if (element.hasAttribute(name)) return element.getAttribute(name);
  }
  for (const item of Array.from(element.attributes)) {
    if (item.localName === local) return item.value;
  }
  return null;
}

function onOff(element: Element | null): boolean {
  if (!element) return false;
  const value = attr(element, "val");
  return value === null || !/^(0|false|off|none)$/i.test(value);
}

function parseXml(text: string): Document {
  return new DOMParser().parseFromString(text, "application/xml");
}

interface StyleInfo {
  name: string;
  outline: number | null;
}

function parseStyles(xml: string | null): Map<string, StyleInfo> {
  const map = new Map<string, StyleInfo>();
  if (!xml) return map;
  const doc = parseXml(xml);
  if (doc.getElementsByTagName("parsererror").length > 0) return map;
  for (const style of Array.from(doc.getElementsByTagName("*"))) {
    if (style.localName !== "style") continue;
    const id = attr(style, "styleId");
    if (!id) continue;
    let name = "";
    let outline: number | null = null;
    for (const child of Array.from(style.children)) {
      if (child.localName === "name") name = attr(child, "val") ?? "";
      if (child.localName === "pPr") {
        const level = childByName(child, "outlineLvl");
        if (level) {
          const value = Number(attr(level, "val"));
          if (Number.isFinite(value) && value >= 0 && value <= 8) outline = value + 1;
        }
      }
    }
    map.set(id, { name, outline });
  }
  return map;
}

function headingLevel(styleId: string | null, styleName: string | null, styles: Map<string, StyleInfo>): number {
  if (styleName) {
    const match = /^(heading|judul)\s*([1-9])$/i.exec(styleName.trim());
    if (match) return Number(match[2]);
  }
  if (styleId) {
    const info = styles.get(styleId);
    if (info) {
      const match = /^(heading|judul)\s*([1-9])$/i.exec(info.name.trim());
      if (match) return Number(match[2]);
      if (info.outline) return info.outline;
    }
    const match = /^heading\s*([1-9])$/i.exec(styleId.trim());
    if (match) return Number(match[1]);
  }
  return 0;
}

interface DocBlock {
  kind: "heading" | "para" | "bullet";
  level: number;
  runs: InlineRun[];
}

function collectRunRuns(node: Element, bold: boolean, italic: boolean, code: boolean, out: InlineRun[]): void {
  for (const child of Array.from(node.children)) {
    if (child.localName === "r") {
      let b = bold;
      let i = italic;
      let c = code;
      const props = childByName(child, "rPr");
      if (props) {
        b = b || onOff(childByName(props, "b"));
        i = i || onOff(childByName(props, "i"));
        const rStyle = childByName(props, "rStyle");
        const styleValue = rStyle ? (attr(rStyle, "val") ?? "").toLowerCase() : "";
        if (styleValue.includes("code") || styleValue.includes("kode")) c = true;
      }
      for (const part of Array.from(child.children)) {
        if (part.localName === "t") {
          const text = part.textContent ?? "";
          if (text) out.push({ text, bold: b, italic: i, code: c });
        } else if (part.localName === "tab") {
          out.push({ text: " ", bold: b, italic: i, code: c });
        } else if (part.localName === "br" || part.localName === "cr") {
          out.push({ text: "\n", bold: b, italic: i, code: c });
        }
      }
    } else if (["hyperlink", "ins", "smartTag", "sdt", "sdtContent", "fldSimple"].includes(child.localName)) {
      collectRunRuns(child, bold, italic, code, out);
    }
  }
}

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
      while (copy.length > 0 && !(copy[0].text = copy[0].text.replace(/^ +/, ""))) copy.shift();
      while (copy.length > 0 && !(copy[copy.length - 1].text = copy[copy.length - 1].text.replace(/ +$/, ""))) copy.pop();
      const merged: InlineRun[] = [];
      for (const run of copy) {
        const last = merged[merged.length - 1];
        if (last && !!last.bold === !!run.bold && !!last.italic === !!run.italic && !!last.code === !!run.code) {
          last.text += run.text;
        } else merged.push({ ...run });
      }
      return merged;
    })
    .filter((line) => plainText(line).trim().length > 0);
}

function coreProperty(core: Document | null, local: string): string {
  if (!core) return "";
  for (const element of Array.from(core.getElementsByTagName("*"))) {
    if (element.localName === local && element.textContent?.trim()) return element.textContent.trim();
  }
  return "";
}

export async function readDocxBytes(
  bytes: Uint8Array,
  fileName: string,
  fingerprint: string,
): Promise<ImportDraft> {
  const files = await readImportZip(bytes);
  const documentBytes = zipEntry(files, "word/document.xml");
  if (!documentBytes) throw new ImportError("Berkas DOCX tidak memuat isi dokumen (word/document.xml).");
  const documentXml = decoder.decode(documentBytes);
  const doc = parseXml(documentXml);
  if (doc.getElementsByTagName("parsererror").length > 0) {
    throw new ImportError("Isi DOCX rusak dan tidak bisa dibaca.");
  }
  const styles = parseStyles(zipEntry(files, "word/styles.xml") ? decoder.decode(zipEntry(files, "word/styles.xml")!) : null);
  const coreBytes = zipEntry(files, "docProps/core.xml");
  const core = coreBytes ? parseXml(decoder.decode(coreBytes)) : null;

  const body = Array.from(doc.getElementsByTagName("*")).find((element) => element.localName === "body") ?? doc.documentElement;
  const blocks: DocBlock[] = [];
  const paragraphs = Array.from(body.getElementsByTagName("*")).filter((element) => element.localName === "p");
  for (const paragraph of paragraphs) {
    const props = childByName(paragraph, "pPr");
    const pStyle = props ? childByName(props, "pStyle") : null;
    const styleId = pStyle ? attr(pStyle, "val") : null;
    const styleInfo = styleId ? styles.get(styleId) : undefined;
    const level = headingLevel(styleId, styleInfo?.name ?? null, styles);
    const bullet = !level && !!(props && childByName(props, "numPr"));
    const runs: InlineRun[] = [];
    collectRunRuns(paragraph, false, false, false, runs);
    for (const line of runsToLines(runs)) {
      if (level > 0) blocks.push({ kind: "heading", level, runs: line });
      else if (bullet) blocks.push({ kind: "bullet", level: 0, runs: line });
      else blocks.push({ kind: "para", level: 0, runs: line });
    }
  }

  const levels = blocks.filter((block) => block.kind === "heading").map((block) => block.level);
  const splitLevel = levels.length > 0 ? Math.min(...levels) : 0;
  const firstHeading = blocks.find((block) => block.kind === "heading");
  const fallbackTitle = titleFromFilename(fileName);
  const title = coreProperty(core, "title") || (firstHeading ? plainText(firstHeading.runs).trim() : "") || fallbackTitle;
  const author = coreProperty(core, "creator");
  const rawChapters: RawChapter[] = [];
  let current: RawChapter | null = null;
  for (const block of blocks) {
    if (block.kind === "heading" && block.level === splitLevel) {
      if (current) rawChapters.push(current);
      current = { title: plainText(block.runs).trim(), lines: [] };
      continue;
    }
    if (!current) current = { title: splitLevel ? "Pembuka" : title, lines: [] };
    const line: ImportLine =
      block.kind === "heading"
        ? { style: "HEADING", runs: block.runs }
        : block.kind === "bullet"
          ? { style: "BULLET", runs: block.runs }
          : { runs: block.runs };
    current.lines.push(line);
  }
  if (current) rawChapters.push(current);

  let coverImage: string | undefined;
  let coverSource: string | undefined;
  const thumbnail = zipEntry(files, "docProps/thumbnail.jpeg") ?? zipEntry(files, "docProps/thumbnail.png");
  if (thumbnail) {
    const mime = mimeFromName("docProps/thumbnail.jpeg") && zipEntry(files, "docProps/thumbnail.jpeg") === thumbnail ? "image/jpeg" : "image/png";
    const url = coverDataUrl(thumbnail, mime);
    if (url) {
      coverImage = url;
      coverSource = url;
    }
  }

  return makeDraft({
    format: "docx",
    title,
    author,
    chapters: chaptersFromLines(rawChapters),
    fileName,
    fileBytes: bytes.byteLength,
    fingerprint,
    coverImage,
    coverSource,
    warnings: ["Tabel, gambar di dalam isi, dan catatan kaki DOCX tidak diimpor; hanya teks dan gayanya yang diambil."],
  });
}
