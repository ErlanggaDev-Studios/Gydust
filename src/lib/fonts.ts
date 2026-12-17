/**
 * Font ekspor dan paket font untuk web.
 * - Lima font buku bawaan ada di public/fonts (sama dengan aset Android).
 * - Paket font diunduh dari public/fontpacks lalu disimpan di IndexedDB.
 * - Font milik pengguna (TTF/OTF) diimpor dan disimpan di IndexedDB.
 * Tidak ada unduhan otomatis kecuali saat pengguna menekan tombol.
 */

import { readZip } from "./zip";

export const CATALOG_URL = "fontpacks/packs.json";
const PACK_BASE = "fontpacks";
const MAX_BYTES = 16_000_000;
const MAX_CUSTOM_FONT_BYTES = 20_000_000;
export const MAX_CUSTOM_FONTS = 10;
const DB_NAME = "libratamentum-fonts";
const DB_STORE = "fonts";

export interface FontPack {
  key: string;
  label: string;
  detail: string;
  fonts: string[];
  bytes: number;
  sha256: string;
  url: string[];
}

export interface InstalledFont {
  /** Nama keluarga font, juga kunci simpanan. */
  family: string;
  /** "user" untuk impor pengguna, atau kunci paket. */
  packKey: string;
  data: ArrayBuffer;
}

export interface ExportFontOption {
  /** Kunci setelan: "literata", ... atau "user:<nama>". */
  key: string;
  label: string;
  /** Font bawaan (ikut folder public/fonts). */
  bundled: boolean;
  /** Benar untuk font impor pengguna dan paket. */
  custom: boolean;
}

export const BUNDLED_FONTS: ExportFontOption[] = [
  { key: "literata", label: "Literata", bundled: true, custom: false },
  { key: "garamond", label: "EB Garamond", bundled: true, custom: false },
  { key: "lora", label: "Lora", bundled: true, custom: false },
  { key: "merriweather", label: "Merriweather", bundled: true, custom: false },
  { key: "crimson", label: "Crimson Pro", bundled: true, custom: false },
];

export function defaultExportFontKey(): string {
  return BUNDLED_FONTS[0].key;
}

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(DB_STORE)) {
        db.createObjectStore(DB_STORE, { keyPath: "family" });
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error("Simpanan font tidak bisa dibuka."));
  });
}

async function readAll(): Promise<InstalledFont[]> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const request = db.transaction(DB_STORE, "readonly").objectStore(DB_STORE).getAll();
    request.onsuccess = () => resolve(request.result as InstalledFont[]);
    request.onerror = () => reject(request.error ?? new Error("Daftar font tidak bisa dibaca."));
  });
}

async function writeFont(font: InstalledFont): Promise<void> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const request = db.transaction(DB_STORE, "readwrite").objectStore(DB_STORE).put(font);
    request.onsuccess = () => resolve();
    request.onerror = () => reject(request.error ?? new Error("Font tidak bisa disimpan."));
  });
}

async function deleteFonts(keys: string[]): Promise<void> {
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const store = db.transaction(DB_STORE, "readwrite").objectStore(DB_STORE);
    for (const key of keys) store.delete(key);
    store.transaction.oncomplete = () => resolve();
    store.transaction.onerror = () => reject(store.transaction.error ?? new Error("Font tidak bisa dihapus."));
  });
  for (const key of keys) registered.delete(key);
}

const registered = new Set<string>();

async function registerFont(font: InstalledFont): Promise<void> {
  if (registered.has(font.family)) return;
  const face = new FontFace(font.family, font.data);
  await face.load();
  document.fonts.add(face);
  registered.add(font.family);
}

/** Semua font terpasang (paket + impor pengguna), sekaligus didaftarkan ke peramban. */
export async function installedFonts(): Promise<InstalledFont[]> {
  const fonts = await readAll();
  for (const font of fonts) {
    try {
      await registerFont(font);
    } catch {
      // Font rusak dilewati.
    }
  }
  return fonts;
}

/** Semua font terpasang (dari paket maupun impor pengguna), sama seperti ExportFonts.custom. */
export async function customFonts(): Promise<ExportFontOption[]> {
  const fonts = await installedFonts();
  return fonts
    .sort((a, b) => a.family.localeCompare(b.family, "id"))
    .map((font) => ({
      key: `user:${font.family}`,
      label: font.family,
      bundled: false,
      custom: true,
    }));
}

export async function allExportFonts(): Promise<ExportFontOption[]> {
  return [...BUNDLED_FONTS, ...(await customFonts())];
}

export function fontLabel(fonts: ExportFontOption[], key: string): string {
  if (key === "ask") return "Tanya setiap ekspor";
  return fonts.find((font) => font.key === key)?.label ?? key;
}

async function bytesOf(response: Response, onProgress: (value: number) => void): Promise<ArrayBuffer> {
  const total = Number(response.headers.get("content-length") ?? 0);
  if (!response.body) {
    const buffer = await response.arrayBuffer();
    onProgress(1);
    return buffer;
  }
  const reader = response.body.getReader();
  const chunks: Uint8Array[] = [];
  let received = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    if (value) {
      chunks.push(value);
      received += value.length;
      if (received > MAX_BYTES) throw new Error("Berkas paket terlalu besar.");
      if (total > 0) onProgress(Math.min(1, received / total));
    }
  }
  const all = new Uint8Array(received);
  let offset = 0;
  for (const chunk of chunks) {
    all.set(chunk, offset);
    offset += chunk.length;
  }
  return all.buffer;
}

async function sha256(buffer: ArrayBuffer): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", buffer);
  return Array.from(new Uint8Array(digest))
    .map((byte) => byte.toString(16).padStart(2, "0"))
    .join("");
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/** Baca katalog paket yang ikut disajikan situs ini. */
export async function fetchCatalog(): Promise<FontPack[]> {
  if (typeof navigator !== "undefined" && navigator.onLine === false) {
    throw new Error("Kamu sedang offline.");
  }
  const response = await fetch(CATALOG_URL, { cache: "no-store" });
  if (!response.ok) throw new Error(`Katalog tidak bisa diunduh (server membalas ${response.status}).`);
  const raw: unknown = await response.json();
  const packs = isRecord(raw) && Array.isArray(raw.packs) ? raw.packs : [];
  return packs.flatMap((item) => {
    if (!isRecord(item) || typeof item.key !== "string" || typeof item.label !== "string") return [];
    return [
      {
        key: item.key,
        label: item.label,
        detail: typeof item.detail === "string" ? item.detail : "",
        fonts: Array.isArray(item.fonts)
          ? item.fonts.filter((value): value is string => typeof value === "string")
          : [],
        bytes: Number(item.bytes) || 0,
        sha256: typeof item.sha256 === "string" ? item.sha256 : "",
        url: [`${PACK_BASE}/${item.key}.libratamentumfont`],
      },
    ];
  });
}

/** Unduh lalu pasang satu paket font. Hash yang tidak cocok ditolak utuh. */
export async function installPack(
  pack: FontPack,
  onProgress: (value: number) => void = () => {},
): Promise<string[]> {
  if (pack.url.length === 0) throw new Error("Paket ini belum punya alamat unduhan.");
  let failure: Error | null = null;
  for (const address of pack.url) {
    try {
      const response = await fetch(address);
      if (!response.ok) throw new Error(`Server membalas ${response.status}.`);
      const buffer = await bytesOf(response, onProgress);
      if (buffer.byteLength < 4_000) throw new Error("Berkas paket terlalu kecil.");
      if (pack.sha256 && (await sha256(buffer)) !== pack.sha256.toLowerCase()) {
        throw new Error("Berkas paket rusak. Silakan unduh ulang.");
      }
      return await installArchive(buffer, pack);
    } catch (error) {
      failure = error instanceof Error ? error : new Error("Paket font tidak bisa diunduh.");
    }
  }
  throw failure ?? new Error("Paket font tidak bisa diunduh.");
}

async function installArchive(buffer: ArrayBuffer, pack: FontPack): Promise<string[]> {
  const files = await readZip(new Uint8Array(buffer));
  const manifestBytes = files.get("pack.json");
  const manifest = manifestBytes
    ? (JSON.parse(new TextDecoder().decode(manifestBytes)) as {
        fonts?: { key: string; label?: string }[];
      })
    : { fonts: pack.fonts.map((label) => ({ key: label, label })) };
  const entries = manifest.fonts ?? [];
  if (entries.length === 0) throw new Error("Paket ini tidak berisi font.");
  const existing = new Set((await readAll()).map((font) => font.family));
  const added: string[] = [];
  for (const item of entries) {
    const family = item.label || item.key;
    const prefix = `fonts/${item.key}-`;
    const file =
      files.get(`${prefix}regular.ttf`) ??
      Array.from(files.entries()).find(
        ([name, value]) => name.startsWith(prefix) && name.endsWith(".ttf") && value.length > 0,
      )?.[1];
    if (!file || existing.has(family)) continue;
    const copy: Uint8Array<ArrayBuffer> = new Uint8Array(file.length);
    copy.set(file);
    const font: InstalledFont = { family, packKey: pack.key, data: copy.buffer };
    try {
      await registerFont(font);
      await writeFont(font);
      added.push(family);
    } catch {
      // Satu font rusak tidak membatalkan isi paket lain.
    }
  }
  if (added.length === 0) throw new Error("Semua font di paket ini sudah terpasang.");
  return added;
}

export async function removeCustomFont(key: string): Promise<void> {
  if (!key.startsWith("user:")) return;
  await deleteFonts([key.slice("user:".length)]);
}

/* ---------- Impor font pengguna (TTF/OTF) ---------- */

function safeName(value: string): string {
  return value
    .replace(/[\\/:*?"<>|]/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 48) || "Font";
}

function looksLikeFont(bytes: Uint8Array): boolean {
  if (bytes.length < 4) return false;
  const tag = String.fromCharCode(bytes[0], bytes[1], bytes[2], bytes[3]);
  if (tag === "OTTO" || tag === "true" || tag === "ttcf") return true;
  return bytes[0] === 0 && bytes[1] === 1;
}

/** Nama keluarga (nameID 1) atau nama lengkap (nameID 4) dari tabel name TTF/OTF. */
export function familyName(bytes: Uint8Array): string | null {
  if (bytes.length < 12) return null;
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const tables = view.getUint16(4, false);
  let nameTable = -1;
  for (let index = 0; index < tables; index += 1) {
    const record = 12 + index * 16;
    if (record + 16 > bytes.length) break;
    if (String.fromCharCode(bytes[record], bytes[record + 1], bytes[record + 2], bytes[record + 3]) === "name") {
      nameTable = view.getUint32(record + 8, false);
      break;
    }
  }
  if (nameTable < 0 || nameTable + 6 > bytes.length) return null;
  const count = view.getUint16(nameTable + 2, false);
  const strings = nameTable + view.getUint16(nameTable + 4, false);
  let full: string | null = null;
  const decoder16 = new TextDecoder("utf-16be");
  const decoder8 = new TextDecoder("latin1");
  for (let index = 0; index < count; index += 1) {
    const record = nameTable + 6 + index * 12;
    if (record + 12 > bytes.length) break;
    const platform = view.getUint16(record, false);
    const nameId = view.getUint16(record + 6, false);
    const length = view.getUint16(record + 8, false);
    const offset = strings + view.getUint16(record + 10, false);
    if (nameId !== 1 && nameId !== 4) continue;
    if (offset < 0 || offset + length > bytes.length) continue;
    let text: string;
    if (platform === 0 || platform === 3) text = decoder16.decode(bytes.subarray(offset, offset + length));
    else if (platform === 1) text = decoder8.decode(bytes.subarray(offset, offset + length));
    else continue;
    const clean = safeName(text);
    if (!clean || [...clean].some((char) => char.charCodeAt(0) < 32)) continue;
    if (nameId === 1) return clean;
    if (full === null) full = clean;
  }
  return full;
}

export interface ImportResult {
  font: ExportFontOption;
  duplicate: boolean;
}

export async function importCustomFont(file: File): Promise<ImportResult> {
  const bytes = new Uint8Array(await file.arrayBuffer());
  if (bytes.length < 1_000) throw new Error("Berkas font terlalu kecil.");
  if (bytes.length > MAX_CUSTOM_FONT_BYTES) throw new Error("Berkas font terlalu besar.");
  if (!looksLikeFont(bytes)) throw new Error("Berkas ini bukan font TrueType atau OpenType.");
  const baseName = file.name.substring(0, file.name.lastIndexOf(".")) || file.name;
  const family = familyName(bytes) || safeName(baseName);
  const bundledSame = BUNDLED_FONTS.find((font) => font.label.toLowerCase() === family.toLowerCase());
  if (bundledSame) return { font: bundledSame, duplicate: true };
  const installed = await readAll();
  const sameFamily = installed.find((font) => font.family.toLowerCase() === family.toLowerCase());
  if (sameFamily) {
    const existing = new Uint8Array(sameFamily.data);
    if (existing.length === bytes.length && existing.every((value, index) => value === bytes[index])) {
      return {
        font: { key: `user:${sameFamily.family}`, label: sameFamily.family, bundled: false, custom: true },
        duplicate: true,
      };
    }
  }
  if (installed.length >= MAX_CUSTOM_FONTS) {
    throw new Error(`Maksimal ${MAX_CUSTOM_FONTS} font milikmu. Hapus salah satu dulu.`);
  }
  let unique = family;
  let counter = 2;
  while (installed.some((font) => font.family.toLowerCase() === unique.toLowerCase())) {
    unique = `${family} ${counter}`;
    counter += 1;
  }
  const copy: Uint8Array<ArrayBuffer> = new Uint8Array(bytes.length);
  copy.set(bytes);
  const font: InstalledFont = { family: unique, packKey: "user", data: copy.buffer };
  try {
    await registerFont(font);
  } catch {
    throw new Error("Font tidak bisa dibaca. Coba berkas lain.");
  }
  await writeFont(font);
  return {
    font: { key: `user:${unique}`, label: unique, bundled: false, custom: true },
    duplicate: false,
  };
}

/* ---------- Memuat font untuk pratinjau, PDF, dan gambar ---------- */

const exportFamilies = new Map<string, string>();
const previewRegistered = new Set<string>();

/** Daftarkan font ekspor ke CSS dan kembalikan nama keluarga CSS-nya. */
export async function loadExportFontCss(key: string): Promise<string> {
  const cached = exportFamilies.get(key);
  if (cached) return cached;
  const bundled = BUNDLED_FONTS.find((font) => font.key === key);
  if (bundled) {
    const css = `LibratamentumExport-${bundled.key}`;
    const styles: Array<[string, string, string]> = [
      ["regular", "normal", "normal"],
      ["bold", "bold", "normal"],
      ["italic", "normal", "italic"],
    ];
    for (const [suffix, weight, style] of styles) {
      const face = new FontFace(css, `url("fonts/${bundled.key}-${suffix}.ttf")`, { weight, style });
      await face.load();
      document.fonts.add(face);
    }
    exportFamilies.set(key, css);
    return css;
  }
  const family = key.startsWith("user:") ? key.slice("user:".length) : key;
  const installed = await installedFonts();
  const font = installed.find((item) => item.family === family);
  if (!font) return "serif";
  await registerFont(font);
  exportFamilies.set(key, `"${family}"`);
  return `"${family}"`;
}

/** Daftarkan pratinjau paket `fontpacks/<key>-preview.ttf` lalu kembalikan nama keluarganya. */
export async function loadPreviewFont(packKey: string): Promise<string | null> {
  const css = `LibratamentumPreview-${packKey}`;
  if (previewRegistered.has(packKey)) return css;
  try {
    const face = new FontFace(css, `url("fontpacks/${packKey}-preview.ttf")`);
    await face.load();
    document.fonts.add(face);
    previewRegistered.add(packKey);
    return css;
  } catch {
    return null;
  }
}

/** Berkas TTF biasa untuk disisipkan ke EPUB. */
export async function exportFontBytes(key: string): Promise<ArrayBuffer | null> {
  const bundled = BUNDLED_FONTS.find((font) => font.key === key);
  if (bundled) {
    try {
      const response = await fetch(`fonts/${bundled.key}-regular.ttf`);
      if (!response.ok) return null;
      return await response.arrayBuffer();
    } catch {
      return null;
    }
  }
  const family = key.startsWith("user:") ? key.slice("user:".length) : key;
  const installed = await installedFonts();
  return installed.find((font) => font.family === family)?.data ?? null;
}

/**
 * Perkiraan karakter yang tidak ada di font: bandingkan lebar karakter dengan
 * lebar glyph pengganti (U+10FFFF). Bukan pengganti penuh hasGlyph Android,
 * tetapi menangkap sebagian besar kotak kosong.
 */
export async function missingGlyphs(key: string, text: string): Promise<string[]> {
  const css = await loadExportFontCss(key);
  if (css === "serif") return [];
  await document.fonts.ready;
  const canvas = document.createElement("canvas");
  const context = canvas.getContext("2d");
  if (!context) return [];
  context.font = `48px ${css}`;
  const missingWidth = context.measureText("\u{10FFFF}").width;
  const missing: string[] = [];
  const checked = new Set<string>();
  const limit = Math.min(text.length, 200_000);
  let index = 0;
  while (index < limit) {
    const code = text.codePointAt(index) ?? 0;
    index += code > 0xffff ? 2 : 1;
    if (/\s/u.test(String.fromCodePoint(code)) || code < 32) continue;
    const char = String.fromCodePoint(code);
    if (checked.has(char)) continue;
    checked.add(char);
    const width = context.measureText(char).width;
    if (width > 0 && Math.abs(width - missingWidth) < 0.01 && char !== "\uFFFD") missing.push(char);
    if (missing.length >= 12) break;
  }
  return missing;
}

/** Ukuran berkas singkat: "932 KB" atau "1,2 MB". */
export function packSize(bytes: number): string {
  if (bytes <= 0) return "";
  if (bytes < 1_000_000) return `${Math.ceil(bytes / 1000)} KB`;
  return `${(bytes / 1_000_000).toFixed(1).replace(".", ",")} MB`;
}
