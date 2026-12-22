/**
 * Pembacaan paket ZIP (DOCX/EPUB) untuk impor web dengan batas keamanan:
 * jumlah entri dan total isi terbuka dibatasi supaya paket raksasa ditolak.
 */

import { readZip } from "../zip";
import { IMPORT_LIMITS, ImportError } from "./types";

export async function readImportZip(bytes: Uint8Array): Promise<Map<string, Uint8Array>> {
  let files: Map<string, Uint8Array>;
  try {
    files = await readZip(bytes);
  } catch {
    throw new ImportError("Berkas paket rusak atau bukan ZIP yang sah.");
  }
  let total = 0;
  for (const data of files.values()) total += data.length;
  if (files.size === 0) throw new ImportError("Berkas paket kosong.");
  if (files.size > IMPORT_LIMITS.zipEntries || total > IMPORT_LIMITS.zipUncompressedBytes) {
    throw new ImportError("Isi paket terlalu besar untuk diimpor.");
  }
  return files;
}

/** Cari entri tanpa peduli huruf besar/kecil nama berkas. */
export function zipEntry(files: Map<string, Uint8Array>, name: string): Uint8Array | null {
  const direct = files.get(name);
  if (direct) return direct;
  const lower = name.toLowerCase();
  for (const [key, value] of files) {
    if (key.toLowerCase() === lower) return value;
  }
  return null;
}

/** Data URL untuk sampul bila jenis gambarnya didukung. */
export function coverDataUrl(bytes: Uint8Array, mime: string): string | undefined {
  const ext = mime.toLowerCase();
  const supported =
    ext === "image/jpeg" || ext === "image/jpg" || ext === "image/png" || ext === "image/webp" || ext === "image/gif";
  if (!supported) return undefined;
  const type = ext === "image/jpg" ? "image/jpeg" : ext;
  let binary = "";
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return `data:${type};base64,${btoa(binary)}`;
}

export function mimeFromName(name: string): string {
  const lower = name.toLowerCase();
  if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
  if (lower.endsWith(".png")) return "image/png";
  if (lower.endsWith(".webp")) return "image/webp";
  if (lower.endsWith(".gif")) return "image/gif";
  if (lower.endsWith(".svg")) return "image/svg+xml";
  return "";
}
