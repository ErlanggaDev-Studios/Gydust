/**
 * Paket font Tinta untuk versi web. Isinya sama dengan paket di aplikasi
 * Android (rilis GitHub tag `fontpack-v1`), tetapi berkasnya ikut disajikan
 * dari situs ini. Rilis GitHub tidak mengirim header CORS, jadi peramban
 * tidak bisa mengunduhnya langsung.
 *
 * Jaringan hanya dipakai saat pengguna menekan tombol daftar atau unduh.
 * Font yang terpasang disimpan di IndexedDB, lalu didaftarkan lewat FontFace.
 */

import { readZip } from "./zip";

/** Berkas paket ikut di folder public/fontpacks. */
export const CATALOG_URL = "fontpacks/packs.json";
const PACK_BASE = "fontpacks";

const MAX_BYTES = 16_000_000;
const DB_NAME = "tinta-fonts";
const DB_STORE = "fonts";

export interface FontPack {
  key: string;
  label: string;
  detail: string;
  fonts: string[];
  bytes: number;
  sha256: string;
  /** Satu atau lebih alamat. Dicoba berurutan. */
  url: string[];
}

export interface PackFont {
  /** Nama keluarga font, dipakai sebagai kunci simpanan. */
  family: string;
  packKey: string;
  data: ArrayBuffer;
}

interface PackManifest {
  pack?: string;
  fonts?: { key: string; label: string; license?: string }[];
}

const registered = new Set<string>();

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

async function readAll(): Promise<PackFont[]> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const request = db.transaction(DB_STORE, "readonly").objectStore(DB_STORE).getAll();
    request.onsuccess = () => resolve(request.result as PackFont[]);
    request.onerror = () => reject(request.error ?? new Error("Daftar font tidak bisa dibaca."));
  });
}

async function write(font: PackFont): Promise<void> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const request = db.transaction(DB_STORE, "readwrite").objectStore(DB_STORE).put(font);
    request.onsuccess = () => resolve();
    request.onerror = () => reject(request.error ?? new Error("Font tidak bisa disimpan."));
  });
}

async function remove(packKey: string): Promise<void> {
  const db = await openDb();
  const keys = (await readAll()).filter((font) => font.packKey === packKey).map((font) => font.family);
  await new Promise<void>((resolve, reject) => {
    const store = db.transaction(DB_STORE, "readwrite").objectStore(DB_STORE);
    for (const key of keys) store.delete(key);
    store.transaction.oncomplete = () => resolve();
    store.transaction.onerror = () =>
      reject(store.transaction.error ?? new Error("Font tidak bisa dihapus."));
  });
  for (const key of keys) registered.delete(key);
}

/** Daftarkan satu font ke peramban. Gagal berarti font rusak. */
async function register(font: PackFont): Promise<void> {
  if (registered.has(font.family)) return;
  const face = new FontFace(font.family, font.data);
  await face.load();
  document.fonts.add(face);
  registered.add(font.family);
}

/** Font yang sudah terpasang. Sekaligus didaftarkan supaya bisa dipakai. */
export async function installedFonts(): Promise<PackFont[]> {
  const fonts = await readAll();
  for (const font of fonts) {
    try {
      await register(font);
    } catch {
      // Font rusak dilewati; sisanya tetap bisa dipakai.
    }
  }
  return fonts;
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

async function fetchBytes(address: string, onProgress: (value: number) => void): Promise<ArrayBuffer> {
  const response = await fetch(address);
  if (!response.ok) throw new Error(`Server membalas ${response.status}.`);
  return bytesOf(response, onProgress);
}

async function sha256(buffer: ArrayBuffer): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", buffer);
  return Array.from(new Uint8Array(digest))
    .map((byte) => byte.toString(16).padStart(2, "0"))
    .join("");
}

/** Baca katalog paket dari rilis GitHub. */
export async function fetchCatalog(): Promise<FontPack[]> {
  const response = await fetch(CATALOG_URL);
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
        url: [`${PACK_BASE}/${item.key}.tintafont`],
      },
    ];
  });
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/**
 * Unduh lalu pasang satu paket. Berkas rusak atau hash yang tidak cocok
 * ditolak utuh. Mengembalikan nama keluarga font yang baru terpasang.
 */
export async function installPack(
  pack: FontPack,
  onProgress: (value: number) => void = () => {},
): Promise<string[]> {
  if (pack.url.length === 0) throw new Error("Paket ini belum punya alamat unduhan.");
  let failure: Error | null = null;

  for (const address of pack.url) {
    try {
      const buffer = await fetchBytes(address, onProgress);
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
  const manifest: PackManifest = manifestBytes
    ? JSON.parse(new TextDecoder().decode(manifestBytes))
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
    if (!file) continue;
    if (existing.has(family)) continue;

    const copy: Uint8Array<ArrayBuffer> = new Uint8Array(file.length);
    copy.set(file);
    const font: PackFont = { family, packKey: pack.key, data: copy.buffer };
    try {
      await register(font);
      await write(font);
      added.push(family);
    } catch {
      // Satu font rusak tidak membatalkan isi paket lainnya.
    }
  }

  if (added.length === 0) throw new Error("Semua font di paket ini sudah terpasang.");
  return added;
}

/** Hapus semua font dari satu paket. */
export async function removePack(packKey: string): Promise<void> {
  await remove(packKey);
}

/** Ukuran berkas dalam bentuk pendek: "932 KB" atau "1,2 MB". */
export function packSize(bytes: number): string {
  if (bytes <= 0) return "";
  if (bytes < 1_000_000) return `${Math.ceil(bytes / 1000)} KB`;
  return `${(bytes / 1_000_000).toFixed(1).replace(".", ",")} MB`;
}
