/**
 * Folder lokal lewat File System Access API (Chromium): folder cadangan
 * otomatis dan folder ekspor. Handle folder disimpan di IndexedDB. Di
 * peramban yang tidak mendukung, semua fungsi mengembalikan null/false dan
 * berkas tetap diunduh ke folder Unduhan.
 */

const DB_NAME = "libratamentum-folders";
const DB_STORE = "handles";

interface DirectoryPickerWindow extends Window {
  showDirectoryPicker?: (options?: { mode?: "read" | "readwrite"; id?: string }) => Promise<FileSystemDirectoryHandle>;
}

export function supportsFolderPicker(): boolean {
  return typeof (window as DirectoryPickerWindow).showDirectoryPicker === "function";
}

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(DB_STORE)) db.createObjectStore(DB_STORE);
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error("Simpanan folder tidak bisa dibuka."));
  });
}

async function saveHandle(slot: "backup" | "export", handle: FileSystemDirectoryHandle): Promise<void> {
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const request = db.transaction(DB_STORE, "readwrite").objectStore(DB_STORE).put(handle, slot);
    request.onsuccess = () => resolve();
    request.onerror = () => reject(request.error ?? new Error("Folder tidak bisa disimpan."));
  });
}

async function loadHandle(slot: "backup" | "export"): Promise<FileSystemDirectoryHandle | null> {
  try {
    const db = await openDb();
    return await new Promise((resolve) => {
      const request = db.transaction(DB_STORE, "readonly").objectStore(DB_STORE).get(slot);
      request.onsuccess = () => resolve((request.result as FileSystemDirectoryHandle | undefined) ?? null);
      request.onerror = () => resolve(null);
    });
  } catch {
    return null;
  }
}

async function deleteHandle(slot: "backup" | "export"): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve) => {
      const request = db.transaction(DB_STORE, "readwrite").objectStore(DB_STORE).delete(slot);
      request.onsuccess = () => resolve();
      request.onerror = () => resolve();
    });
  } catch {
    // Abaikan.
  }
}

export async function pickFolder(slot: "backup" | "export"): Promise<FileSystemDirectoryHandle | null> {
  const picker = (window as DirectoryPickerWindow).showDirectoryPicker;
  if (!picker) return null;
  try {
    const handle = await picker({ mode: "readwrite", id: `libratamentum-${slot}` });
    await saveHandle(slot, handle);
    return handle;
  } catch {
    return null;
  }
}

export async function getFolder(slot: "backup" | "export"): Promise<FileSystemDirectoryHandle | null> {
  return loadHandle(slot);
}

export async function forgetFolder(slot: "backup" | "export"): Promise<void> {
  await deleteHandle(slot);
}

/** Pemeriksaan izin tulis tanpa memunculkan prompt peramban. */
type PermissionHandle = {
  queryPermission?: (descriptor: { mode: "read" | "readwrite" }) => Promise<PermissionState>;
  requestPermission?: (descriptor: { mode: "read" | "readwrite" }) => Promise<PermissionState>;
};

/**
 * Cek izin tulis. Bila [prompt] false (cadangan otomatis saat halaman dimuat
 * atau ditutup), izin hanya ditanya lewat `queryPermission`; prompt tidak
 * pernah muncul tanpa aksi pengguna.
 */
export async function ensureFolderPermission(
  handle: FileSystemDirectoryHandle | PermissionHandle,
  prompt: boolean,
): Promise<boolean> {
  try {
    const perm = handle as PermissionHandle;
    if (!perm.queryPermission) return true;
    const query = await perm.queryPermission({ mode: "readwrite" });
    if (query === "granted") return true;
    if (!prompt || !perm.requestPermission) return false;
    const request = await perm.requestPermission({ mode: "readwrite" });
    return request === "granted";
  } catch {
    return false;
  }
}

/** Status izin folder tersimpan (hanya query, tanpa prompt). */
export async function folderPermission(slot: "backup" | "export"): Promise<PermissionState> {
  const handle = await loadHandle(slot);
  if (!handle) return "denied";
  return (await ensureFolderPermission(handle, false)) ? "granted" : "prompt";
}

/** Benar bila folder tersimpan masih punya izin tulis, tanpa meminta izin. */
export async function hasFolderPermission(slot: "backup" | "export"): Promise<boolean> {
  return (await folderPermission(slot)) === "granted";
}

/** Riwayat 7 hari: satu berkas per hari dalam seminggu, ditulis sekali sehari. */
async function writeDaily(handle: FileSystemDirectoryHandle, data: Blob | string): Promise<void> {
  const now = new Date();
  if (localStorage.getItem("gydust.cadangan.hari") === now.toDateString()) return;
  const file = await handle.getFileHandle(`libratamentum-cadangan-hari-${now.getDay() + 1}.json`, { create: true });
  const writable = await file.createWritable();
  await writable.write(data);
  await writable.close();
  localStorage.setItem("gydust.cadangan.hari", now.toDateString());
}

/** Tulis berkas ke folder. Mengembalikan nama berkas atau null bila gagal. */
export async function writeToFolder(
  slot: "backup" | "export",
  filename: string,
  data: Blob | string,
  handleOverride?: FileSystemDirectoryHandle,
  options?: { prompt?: boolean },
): Promise<string | null> {
  const handle = handleOverride ?? (await loadHandle(slot));
  if (!handle) return null;
  const prompt = options?.prompt !== false;
  if (!(await ensureFolderPermission(handle, prompt))) return null;
  try {
    const file = await handle.getFileHandle(filename, { create: true });
    const writable = await file.createWritable();
    await writable.write(typeof data === "string" ? new Blob([data], { type: "application/json" }) : data);
    await writable.close();
    if (slot === "backup" && filename === "libratamentum-cadangan.json") {
      await writeDaily(handle, data).catch(() => {});
    }
    return filename;
  } catch {
    return null;
  }
}

/** Baca berkas dari folder bila ada. */
export async function readFromFolder(
  slot: "backup" | "export",
  filename: string,
): Promise<string | null> {
  const handle = await loadHandle(slot);
  if (!handle || !(await ensureFolderPermission(handle, false))) return null;
  try {
    const file = await handle.getFileHandle(filename);
    return await (await file.getFile()).text();
  } catch {
    return null;
  }
}
