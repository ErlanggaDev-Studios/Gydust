/**
 * Pembersih sisa penyimpanan token OAuth web lama di IndexedDB.
 *
 * Mesin Google Drive sekarang memakai access token di memori dan refresh token
 * di cookie HttpOnly dari server, jadi tidak ada lagi token yang dibaca atau
 * ditulis ke IndexedDB. Fungsi di sini hanya menghapus salinan lama yang aman.
 */

import { STORAGE_KEY } from "./defaults";

export type TokenProvider = "google" | "dropbox";

const DB_NAME = "libratamentum-tokens";
const STORE = "tokens";

function hasIndexedDb(): boolean {
  return typeof indexedDB !== "undefined";
}

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE)) db.createObjectStore(STORE);
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error("IndexedDB tidak tersedia."));
  });
}

export async function clearTokens(provider: TokenProvider): Promise<void> {
  if (!hasIndexedDb()) return;
  try {
    const db = await openDb();
    await new Promise<void>((resolve) => {
      const tx = db.transaction(STORE, "readwrite");
      tx.objectStore(STORE).delete(provider);
      tx.oncomplete = () => {
        db.close();
        resolve();
      };
      tx.onerror = () => resolve();
    });
  } catch {
    // Abaikan: token mungkin memang belum ada.
  }
}

/**
 * Hapus token Dropbox lama yang tertinggal di `libratamentum.v1` (localStorage).
 * Token hanya dipertahankan bila penyedia aktif masih Dropbox; data buku, bab,
 * setelan, dan antrean sinkron tidak disentuh. Mengembalikan true bila ada yang dihapus.
 */
export function cleanupLegacyDropboxStorage(): boolean {
  if (typeof localStorage === "undefined") return false;
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return false;
    const root = JSON.parse(raw) as { settings?: { sync?: Record<string, unknown> } };
    const sync = root?.settings?.sync;
    if (!sync || sync.provider === "dropbox") return false;
    const hasToken = Boolean(sync.accessToken) || Boolean(sync.refreshToken) || Number(sync.tokenExpiresAt) > 0;
    if (!hasToken) return false;
    sync.accessToken = "";
    sync.refreshToken = "";
    sync.tokenExpiresAt = 0;
    localStorage.setItem(STORAGE_KEY, JSON.stringify(root));
    return true;
  } catch {
    return false;
  }
}

/**
 * Bersihkan semua sisa token Dropbox lama: kunci lama di localStorage dan
 * salinan IndexedDB `dropbox`. Token Google (cookie sesi) tidak disentuh.
 */
export async function cleanupLegacyDropboxTokens(): Promise<void> {
  cleanupLegacyDropboxStorage();
  await clearTokens("dropbox");
}
