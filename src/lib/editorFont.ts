/** Pilihan huruf editor untuk menu "Ganti font". Tidak menyentuh huruf ekspor. */

import type { ExportFontOption } from "./fonts";
import type { Settings } from "./types";

export type EditorBaseFont = "serif" | "sans" | "mono";

export interface EditorFontChoice {
  id: string;
  label: string;
  /** Terisi untuk huruf bawaan serif/sans/mono. */
  base: EditorBaseFont | null;
  /** Terisi untuk font milik pengguna (kunci `user:...`). */
  key: string | null;
}

export function editorFontChoices(custom: ExportFontOption[]): EditorFontChoice[] {
  return [
    { id: "base:serif", label: "Serif", base: "serif", key: null },
    { id: "base:sans", label: "Sans", base: "sans", key: null },
    { id: "base:mono", label: "Mono", base: "mono", key: null },
    ...custom.map((font) => ({
      id: `custom:${font.key}`,
      label: font.label,
      base: null,
      key: font.key,
    })),
  ];
}

export function selectedEditorFontId(
  settings: Pick<Settings, "font" | "editorFontKey">,
): string {
  return settings.editorFontKey ? `custom:${settings.editorFontKey}` : `base:${settings.font}`;
}

/** Setelan yang diubah saat memilih huruf. `exportFont` tidak ikut berubah. */
export function editorFontPatch(
  choice: EditorFontChoice,
): Partial<Pick<Settings, "font" | "editorFontKey">> {
  if (choice.base) return { font: choice.base, editorFontKey: "" };
  return { editorFontKey: choice.key ?? "" };
}
