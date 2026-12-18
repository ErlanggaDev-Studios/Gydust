/**
 * Penyimpanan token OAuth web di IndexedDB asal aplikasi, terpisah dari
 * `libratamentum.v1` (naskah) dan tidak ikut ekspor JSON. Token tidak pernah
 * ditulis ke localStorage.
 */

export type TokenProvider = "google" | "dropbox";

export interface StoredTokens {
  accessToken: string;
  refreshToken: string;
  expiresAt: number;
}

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

export async function readTokens(provider: TokenProvider): Promise<StoredTokens | null> {
  if (!hasIndexedDb()) return null;
  try {
    const db = await openDb();
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE, "readonly");
      const request = tx.objectStore(STORE).get(provider);
      request.onsuccess = () => {
        const value = request.result as StoredTokens | undefined;
        resolve(value && typeof value.accessToken === "string" ? value : null);
      };
      request.onerror = () => reject(request.error ?? new Error("Gagal membaca token."));
      tx.oncomplete = () => db.close();
    });
  } catch {
    return null;
  }
}

export async function saveTokens(provider: TokenProvider, tokens: StoredTokens): Promise<void> {
  if (!hasIndexedDb()) return;
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(STORE, "readwrite");
    tx.objectStore(STORE).put({ ...tokens }, provider);
    tx.oncomplete = () => {
      db.close();
      resolve();
    };
    tx.onerror = () => reject(tx.error ?? new Error("Gagal menyimpan token."));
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
