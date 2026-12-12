import type { Doc } from "./types";

export type BlockKind = "h1" | "h2" | "h3" | "p" | "quote";

export interface Block {
  kind: BlockKind;
  text: string;
}

/** Buang penanda Markdown sebaris, sisakan teksnya. */
function inline(text: string): string {
  return text
    .replace(/!\[([^\]]*)\]\([^)]*\)/g, "$1")
    .replace(/\[([^\]]+)\]\([^)]*\)/g, "$1")
    .replace(/(\*\*|__)(.+?)\1/g, "$2")
    .replace(/(\*|_)(.+?)\1/g, "$2")
    .replace(/~~(.+?)~~/g, "$1")
    .replace(/`([^`]+)`/g, "$1")
    .trim();
}

/**
 * Ubah isi naskah menjadi blok paragraf untuk PDF, DOCX, dan EPUB.
 * Markdown dibaca sebagai judul, kutipan, dan paragraf. Teks biasa
 * dibagi pada baris kosong.
 */
export function toBlocks(doc: Doc): Block[] {
  const source = doc.body.replace(/\r\n/g, "\n").trim();
  if (!source) return [{ kind: "p", text: "" }];
  if (!doc.markdown) {
    return source
      .split(/\n{2,}/)
      .map((paragraph) => ({ kind: "p" as const, text: paragraph.replace(/\n/g, " ").trim() }))
      .filter((block) => block.text.length > 0);
  }

  const blocks: Block[] = [];
  let buffer: string[] = [];
  const flush = () => {
    const text = buffer.join(" ").trim();
    if (text) blocks.push({ kind: "p", text });
    buffer = [];
  };

  for (const raw of source.split("\n")) {
    const line = raw.trimEnd();
    if (!line.trim()) {
      flush();
      continue;
    }
    if (/^```/.test(line)) {
      flush();
      continue;
    }
    const heading = line.match(/^(#{1,3})\s+(.*)$/);
    if (heading) {
      flush();
      const kind = (["h1", "h2", "h3"] as const)[heading[1].length - 1];
      blocks.push({ kind, text: inline(heading[2]) });
      continue;
    }
    if (/^\s*>/.test(line)) {
      flush();
      blocks.push({ kind: "quote", text: inline(line.replace(/^\s*>\s?/, "")) });
      continue;
    }
    if (/^\s*([-*+]|\d+[.)])\s+/.test(line)) {
      flush();
      blocks.push({ kind: "p", text: `• ${inline(line.replace(/^\s*([-*+]|\d+[.)])\s+/, ""))}` });
      continue;
    }
    if (/^\s*(-{3,}|\*{3,})\s*$/.test(line)) {
      flush();
      continue;
    }
    buffer.push(inline(line));
  }
  flush();
  return blocks.length > 0 ? blocks : [{ kind: "p", text: "" }];
}

/** Pisahkan data URL gambar menjadi MIME dan isi biner. */
export function imageFromDataUrl(value: string): { mime: string; bytes: Uint8Array } | null {
  const match = value.match(/^data:([^;,]+);base64,(.*)$/);
  if (!match) return null;
  try {
    const binary = atob(match[2]);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
    return { mime: match[1], bytes };
  } catch {
    return null;
  }
}
