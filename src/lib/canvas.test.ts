import { describe, expect, it } from "vitest";
import { wrapRuns } from "./canvas";
import type { Run } from "./blocks";

/** Canvas palsu: lebar huruf tetap 10 px supaya susunan baris mudah diuji. */
function fakeContext(): CanvasRenderingContext2D {
  return {
    font: "",
    measureText(text: string) {
      return { width: [...text].length * 10 } as TextMetrics;
    },
  } as unknown as CanvasRenderingContext2D;
}

function run(text: string, bold = false): Run {
  return { text, bold, italic: false, code: false };
}

function lineText(line: Run[]): string {
  return line.map((item) => item.text).join("");
}

describe("wrapRuns", () => {
  it("memakai potongan spasi sendiri, bukan seluruh teks run", () => {
    const lines = wrapRuns(fakeContext(), [run("satu dua tiga")], 80, 24, "serif");
    expect(lines.map(lineText)).toEqual(["satu dua", "tiga"]);
    expect(lines.every((line) => line.every((item) => item.text.length <= 4))).toBe(true);
  });

  it("setiap kata dan spasi muncul tepat sekali sesuai urutan", () => {
    const text = "Hujan turun pelan di kota tua yang sunyi malam ini";
    const lines = wrapRuns(fakeContext(), [run(text)], 100, 24, "serif");
    expect(lines.map(lineText).join(" ")).toBe(text);
    expect(lines.map((line) => line.map((item) => item.text).join("")).join(" ")).not.toContain(
      "Hujan turun pelan di kota tua yang sunyi malam iniHujan",
    );
  });

  it("mempertahankan gaya tebal pada kata dan spasi run yang sama", () => {
    const lines = wrapRuns(
      fakeContext(),
      [run("awal ", true), run("tengah kata", false)],
      70,
      24,
      "serif",
    );
    expect(lines.map(lineText)).toEqual(["awal", "tengah", "kata"]);
    expect(lines[0].every((item) => item.bold)).toBe(true);
    expect(lines[1].every((item) => !item.bold)).toBe(true);
  });

  it("memecah kata yang lebih lebar dari baris tanpa menggandakan teks", () => {
    const lines = wrapRuns(fakeContext(), [run("abcdefghij")], 40, 24, "serif");
    expect(lines.map(lineText)).toEqual(["abcd", "efgh", "ij"]);
  });
});
