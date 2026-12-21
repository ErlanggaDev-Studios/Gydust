import { describe, expect, it } from "vitest";
import { editorFontChoices, editorFontPatch, selectedEditorFontId } from "./editorFont";

const custom = [
  { key: "user:Catatan", label: "Catatan", bundled: false, custom: true },
  { key: "user:Puisi", label: "Puisi", bundled: false, custom: true },
];

describe("pilihan huruf editor", () => {
  it("menyusun serif, sans, mono lalu font milik pengguna", () => {
    const choices = editorFontChoices(custom);
    expect(choices.map((choice) => choice.label)).toEqual(["Serif", "Sans", "Mono", "Catatan", "Puisi"]);
    expect(choices.map((choice) => choice.id)).toEqual([
      "base:serif",
      "base:sans",
      "base:mono",
      "custom:user:Catatan",
      "custom:user:Puisi",
    ]);
  });

  it("menandai pilihan aktif dari setelan yang ada", () => {
    expect(selectedEditorFontId({ font: "mono", editorFontKey: "" })).toBe("base:mono");
    expect(selectedEditorFontId({ font: "serif", editorFontKey: "user:Puisi" })).toBe(
      "custom:user:Puisi",
    );
  });

  it("mengubah huruf editor tanpa menyentuh setelan huruf ekspor", () => {
    const choices = editorFontChoices(custom);
    expect(editorFontPatch(choices[1])).toEqual({ font: "sans", editorFontKey: "" });
    expect(editorFontPatch(choices[4])).toEqual({ editorFontKey: "user:Puisi" });
    expect(editorFontPatch(choices[4])).not.toHaveProperty("exportFont");
  });
});
