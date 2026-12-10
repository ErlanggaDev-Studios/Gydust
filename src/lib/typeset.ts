/**
 * Perapihan naskah tanpa jaringan: semua aturan berupa regex dan daftar kata.
 * Blok kode, kode sebaris, dan tautan tidak pernah diubah.
 */

export interface TypesetResult {
  text: string;
  fixes: number;
}

/** Kata baku yang aman diganti utuh (batas kata), bukan di tengah kata lain. */
const BAKU: Array<[RegExp, string]> = [
  [/\baktifitas\b/gi, "aktivitas"],
  [/\banalisa\b/gi, "analisis"],
  [/\bapotik\b/gi, "apotek"],
  [/\bhimbau\b/gi, "imbau"],
  [/\bijin\b/gi, "izin"],
  [/\bjaman\b/gi, "zaman"],
  [/\bkatagori\b/gi, "kategori"],
  [/\bkwalitas\b/gi, "kualitas"],
  [/\bmerubah\b/gi, "mengubah"],
  [/\bmetoda\b/gi, "metode"],
  [/\bnasehat\b/gi, "nasihat"],
  [/\bobyek\b/gi, "objek"],
  [/\bpraktek\b/gi, "praktik"],
  [/\bpropinsi\b/gi, "provinsi"],
  [/\bresiko\b/gi, "risiko"],
  [/\bsilahkan\b/gi, "silakan"],
  [/\bsistim\b/gi, "sistem"],
  [/\btehnik\b/gi, "teknik"],
  [/\btehnologi\b/gi, "teknologi"],
];

const INLINE_CODE_OR_URL = /```[\s\S]*?```|`[^`\n]+`|https?:\/\/[^\s)>\]]+/g;

function keepCase(match: string, replacement: string): string {
  const first = match[0];
  if (first && first === first.toUpperCase() && first !== first.toLowerCase()) {
    return replacement[0].toUpperCase() + replacement.slice(1);
  }
  return replacement;
}

export function typeset(source: string): TypesetResult {
  let fixes = 0;

  const rule = (
    text: string,
    pattern: RegExp,
    replacer: string | ((substring: string, ...args: string[]) => string),
  ): string => {
    const hits = text.match(pattern);
    if (!hits || hits.length === 0) return text;
    fixes += hits.length;
    return text.replace(pattern, replacer as string);
  };

  const lines = source.replace(/\r\n/g, "\n").split("\n");
  const codeLine = new Array<boolean>(lines.length).fill(false);
  let fence = false;
  for (let index = 0; index < lines.length; index += 1) {
    const trimmed = lines[index].trim();
    if (/^(```|~~~)/.test(trimmed)) {
      codeLine[index] = true;
      fence = !fence;
      continue;
    }
    if (fence) codeLine[index] = true;
  }

  const out = lines.map((line, index) => {
    if (codeLine[index]) return line;

    // Lindungi kode sebaris dan tautan supaya aturan di bawah tidak merusaknya.
    const kept: string[] = [];
    let text = line.replace(INLINE_CODE_OR_URL, (match) => {
      kept.push(match);
      return `\u0000${kept.length - 1}\u0001`;
    });

    text = rule(text, /[ \t]+$/g, "");
    text = rule(text, /([^\s])[ \t]{2,}/g, "$1 ");
    text = rule(text, /\.{3,}/g, "…");
    text = rule(text, /--+/g, "—");
    text = rule(text, /!{2,}/g, "!");
    text = rule(text, /\?{2,}/g, "?");
    text = rule(text, /,{2,}/g, ",");
    text = rule(text, /[ \t]+([,.;:!?…])/g, "$1");
    text = rule(text, /([,;:!?…])[ \t]{2,}/g, "$1 ");
    // Satu spasi sesudah tanda baca, kecuali angka, tanda kutip penutup, dan kurung tutup.
    text = rule(text, /([,;:])(?=[^\s\d”’)\]}.,;:!?…])/g, "$1 ");
    text = rule(text, /"([^"\n]{1,400})"/g, "“$1”");
    text = rule(text, /(^|\s)'([^'\n]{1,200})'(?=\s|[.,!?;:]|$)/g, "$1‘$2’");
    text = rule(text, /“\s+/g, "“");
    text = rule(text, /\s+”/g, "”");
    text = rule(text, /‘\s+/g, "‘");
    text = rule(text, /\s+’/g, "’");
    text = rule(text, /(\d)[ \t]+(kg|km|cm|mm|ml|gram|liter|%)\b/g, "$1\u00A0$2");
    text = rule(text, /^(#{1,6})[ \t]+/g, "$1 ");

    for (const [pattern, replacement] of BAKU) {
      text = rule(text, pattern, (match) => keepCase(match, replacement));
    }

    return text.replace(/\u0000(\d+)\u0001/g, (_match, key: string) => kept[Number(key)] ?? "");
  });

  // Paling banyak satu baris kosong, dan tidak ada baris kosong di tepi.
  const compact: string[] = [];
  for (let index = 0; index < out.length; index += 1) {
    if (out[index].trim() === "" && !codeLine[index]) {
      if (compact.length === 0 || compact[compact.length - 1] === "") continue;
      compact.push("");
      continue;
    }
    compact.push(out[index]);
  }
  while (compact.length > 0 && compact[compact.length - 1] === "") compact.pop();

  return { text: compact.join("\n"), fixes };
}
