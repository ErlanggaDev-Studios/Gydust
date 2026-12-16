/**
 * Pembaca Markdown kecil untuk mesin ekspor. Menghasilkan blok dengan
 * gaya sebaris (tebal, miring, kode) supaya PDF, DOCX, EPUB, HTML, dan
 * gambar mempertahankan format naskah.
 */

export type BlockKind = "h1" | "h2" | "h3" | "p" | "quote" | "bullet" | "rule";

export interface Run {
  text: string;
  bold: boolean;
  italic: boolean;
  code: boolean;
}

export interface Block {
  kind: BlockKind;
  runs: Run[];
}

function run(text: string, bold = false, italic = false, code = false): Run {
  return { text, bold, italic, code };
}

function pushRun(runs: Run[], next: Run): void {
  if (!next.text) return;
  const last = runs[runs.length - 1];
  if (last && last.bold === next.bold && last.italic === next.italic && last.code === next.code) {
    last.text += next.text;
  } else {
    runs.push(next);
  }
}

/** Baca penanda **tebal**, *miring*, ***keduanya***, dan `kode`. */
export function inlineRuns(source: string): Run[] {
  const runs: Run[] = [];
  let bold = false;
  let italic = false;
  let code = false;
  let buffer = "";
  const flush = () => {
    if (buffer) {
      pushRun(runs, run(buffer, bold, italic, code));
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
    if (!code && source.startsWith("***", i)) {
      flush();
      bold = !bold;
      italic = !italic;
      i += 3;
      continue;
    }
    if (!code && source.startsWith("**", i)) {
      flush();
      bold = !bold;
      i += 2;
      continue;
    }
    if (!code && char === "*") {
      flush();
      italic = !italic;
      i += 1;
      continue;
    }
    if (char === "`") {
      flush();
      code = !code;
      i += 1;
      continue;
    }
    buffer += char;
    i += 1;
  }
  flush();
  if (runs.length === 0) runs.push(run(""));
  return runs;
}

/** Ubah Markdown menjadi blok per baris; baris kosong memisahkan paragraf. */
export function parseBlocks(markdown: string): Block[] {
  const blocks: Block[] = [];
  const lines = markdown.replace(/\r\n/g, "\n").split("\n");
  for (const rawLine of lines) {
    const line = rawLine.replace(/\s+$/, "");
    if (!line.trim()) continue;
    if (/^\s*(-{3,}|\*{3,})\s*$/.test(line)) {
      blocks.push({ kind: "rule", runs: [] });
      continue;
    }
    const heading = /^(#{1,3})\s+(.*)$/.exec(line);
    if (heading) {
      const kind = (["h1", "h2", "h3"] as const)[heading[1].length - 1];
      blocks.push({ kind, runs: inlineRuns(heading[2]) });
      continue;
    }
    if (/^>\s?/.test(line)) {
      blocks.push({ kind: "quote", runs: inlineRuns(line.replace(/^>\s?/, "")) });
      continue;
    }
    if (/^[-*+]\s+/.test(line)) {
      blocks.push({ kind: "bullet", runs: inlineRuns(line.replace(/^[-*+]\s+/, "")) });
      continue;
    }
    blocks.push({ kind: "p", runs: inlineRuns(line) });
  }
  return blocks;
}

export function plainRuns(runs: Run[]): string {
  return runs.map((item) => item.text).join("");
}

export function plainBlock(block: Block): string {
  return plainRuns(block.runs);
}
