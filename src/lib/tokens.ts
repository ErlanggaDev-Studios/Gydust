/**
 * Pembersih sisa penyimpanan token OAuth web lama di IndexedDB.
 *
 * Mesin Google Drive sekarang memakai access token di memori dan refresh token
 * di cookie HttpOnly dari server, jadi tidak ada lagi token yang dibaca atau
 * ditulis ke IndexedDB. Fungsi di sini hanya menghapus salinan lama yang aman.
 */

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
