/**
 * Cadangan Gydust untuk web: baca cadangan Android (skema 2) dan cadangan web
 * lama (`docs`), ekspor JSON tanpa rahasia, serta gabung tanpa menghapus tulisan
 * (port Merge.kt dan StoreBackup.kt).
 */

import type {
  AppData,
  Book,
  Chapter,
  DayStat,
  Settings,
  Snapshot,
  StyleSpan,
  SyncSettings,
  Tombstone,
  Volume,
} from "./types";
import {
  DEFAULT_PHRASES,
  DEFAULT_SETTINGS,
  DEFAULT_SYNC,
  MAX_SNAPSHOTS,
  SCHEMA_VERSION,
  TOMBSTONE_TTL_MILLIS,
} from "./defaults";
import { markdownToRich } from "./richtext";
import { countWords, uid } from "./text";

type Raw = Record<string, unknown>;

function isObject(value: unknown): value is Raw {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function obj(value: unknown): Raw {
  return isObject(value) ? value : {};
}

function items(value: unknown): Raw[] {
  return Array.isArray(value) ? value.filter(isObject) : [];
}

function text(value: unknown): string | undefined {
  return typeof value === "string" ? value : undefined;
}

function num(value: unknown): number {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim() !== "" && Number.isFinite(Number(value))) return Number(value);
  return 0;
}

function flag(value: unknown): boolean {
  return value === true;
}

function strings(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((item): item is string => typeof item === "string") : [];
}

function cleanSpans(value: unknown): StyleSpan[] {
  const styles = new Set(["BOLD", "ITALIC", "CODE", "HEADING", "BULLET", "QUOTE"]);
  return items(value)
    .map((item) => ({
      start: Math.max(0, Math.round(num(item.start))),
      end: Math.max(0, Math.round(num(item.end))),
      style: (text(item.style) ?? "") as StyleSpan["style"],
    }))
    .filter((span) => styles.has(span.style) && span.end >= span.start);
}

function normalizeSync(value: unknown): SyncSettings {
  const raw = obj(value);
  const provider = text(raw.provider) ?? "off";
  const providers = ["off", "webdav", "drive", "dropbox", "github", "lan"];
  return {
    ...DEFAULT_SYNC,
    enabled: flag(raw.enabled),
    provider: (providers.includes(provider) ? provider : "off") as SyncSettings["provider"],
    uploadOnClose: raw.uploadOnClose === undefined ? true : flag(raw.uploadOnClose),
    mergeOnOpen: raw.mergeOnOpen === undefined ? true : flag(raw.mergeOnOpen),
    webdavUrl: text(raw.webdavUrl) ?? "",
    webdavUser: text(raw.webdavUser) ?? "",
    webdavPassword: text(raw.webdavPassword) ?? "",
    githubRepo: text(raw.githubRepo) ?? "",
    githubPath: text(raw.githubPath) ?? "libratamentum.json",
    githubBranch: text(raw.githubBranch) || "main",
    githubToken: text(raw.githubToken) ?? "",
    clientId: text(raw.clientId) ?? "",
    clientSecret: text(raw.clientSecret) ?? "",
    // Token OAuth hanya untuk Dropbox lama; penyedia lain tidak boleh menyimpannya.
    accessToken: provider === "dropbox" ? (text(raw.accessToken) ?? "") : "",
    refreshToken: provider === "dropbox" ? (text(raw.refreshToken) ?? "") : "",
    tokenExpiresAt: provider === "dropbox" ? num(raw.tokenExpiresAt) : 0,
    lastSyncAt: num(raw.lastSyncAt),
    lastError: text(raw.lastError) ?? "",
    portableUpdatedAt: num(raw.portableUpdatedAt),
  };
}

export function normalizeSettings(value: unknown): Settings {
  const raw = obj(value);
  const theme = text(raw.theme);
  const font = text(raw.font);
  const profile = obj(raw.profile);
  const phrases = strings(raw.phrases).map((item) => item.trim()).filter(Boolean);
  return {
    theme: theme === "sepia" || theme === "malam" || theme === "grafit" ? theme : "kertas",
    fontSize: Math.min(32, Math.max(12, num(raw.fontSize) || DEFAULT_SETTINGS.fontSize)),
    lineHeight: Math.min(3, Math.max(1.1, num(raw.lineHeight) || DEFAULT_SETTINGS.lineHeight)),
    font: font === "sans" || font === "mono" ? font : "serif",
    dailyGoal: Math.min(10_000, Math.max(50, Math.round(num(raw.dailyGoal) || 500))),
    widthDp: Math.min(1200, Math.max(360, Math.round(num(raw.widthDp) || 720))),
    paragraphSpacing:
      typeof raw.paragraphSpacing === "number" ? Math.min(1.5, Math.max(0, raw.paragraphSpacing)) : 0.6,
    rulings: flag(raw.rulings),
    phrases: phrases.length > 0 ? phrases : [...DEFAULT_PHRASES],
    lastDocId: text(raw.lastDocId) ?? null,
    exportFont: text(raw.exportFont) || "ask",
    seenExportFontTip: flag(raw.seenExportFontTip),
    autoBackup: flag(raw.autoBackup),
    backupFolder: text(raw.backupFolder) ?? "",
    backupDocUri: text(raw.backupDocUri) ?? "",
    lastBackupAt: num(raw.lastBackupAt),
    exportFolder: text(raw.exportFolder) ?? "",
    editorFontKey: text(raw.editorFontKey) ?? "",
    profile: {
      penName: text(profile.penName) ?? "",
      fullName: text(profile.fullName) ?? "",
      bio: text(profile.bio) ?? "",
    },
    sync: normalizeSync(raw.sync),
  };
}

function normalizeTombstones(value: unknown, now: number): Tombstone[] {
  return items(value)
    .map((item): Tombstone | null => {
      const id = text(item.id)?.trim();
      const kind = text(item.kind);
      const deletedAt = num(item.deletedAt);
      if (!id || (kind !== "book" && kind !== "chapter" && kind !== "volume") || deletedAt <= 0) return null;
      return { id, kind, deletedAt };
    })
    .filter((item): item is Tombstone => item !== null && now - item.deletedAt < TOMBSTONE_TTL_MILLIS);
}

function normalizeBook(raw: Raw, fallbackTime: number): Book | null {
  const id = text(raw.id)?.trim();
  if (!id) return null;
  const volumes: Volume[] = items(raw.volumes)
    .map((volume) => {
      const volumeId = text(volume.id)?.trim();
      if (!volumeId) return null;
      return { id: volumeId, title: text(volume.title) || "Bagian baru" };
    })
    .filter((volume): volume is Volume => volume !== null);
  return {
    id,
    title: text(raw.title)?.trim() || "Tanpa judul",
    author: text(raw.author) ?? "",
    tags: strings(raw.tags).map((tag) => tag.trim()).filter(Boolean),
    cover: Math.min(4, Math.max(0, Math.round(num(raw.cover)))),
    coverImage: text(raw.coverImage) ?? "",
    coverSource: text(raw.coverSource) ?? undefined,
    volumes,
    createdAt: num(raw.createdAt) || fallbackTime,
    updatedAt: num(raw.updatedAt) || fallbackTime,
    deletedAt: num(raw.deletedAt) > 0 ? num(raw.deletedAt) : null,
  };
}

function normalizeSnapshot(raw: Raw, fallbackTime: number): Snapshot | null {
  const chapterId = text(raw.chapterId)?.trim();
  if (!chapterId) return null;
  const kind = text(raw.kind);
  return {
    id: text(raw.id) || `${chapterId}-${num(raw.createdAt) || fallbackTime}`,
    chapterId,
    body: text(raw.body) ?? "",
    kind:
      kind === "manual" || kind === "sebelum-pulih" || kind === "sebelum-ganti" || kind === "konflik"
        ? kind
        : "auto",
    createdAt: num(raw.createdAt) || fallbackTime,
    title: text(raw.title) ?? "",
    spans: cleanSpans(raw.spans),
  };
}

function normalizeChapter(raw: Raw, bookIds: Set<string>, volumeIds: Set<string>, fallbackTime: number): Chapter | null {
  const id = text(raw.id)?.trim();
  const bookId = text(raw.bookId);
  if (!id || !bookId || !bookIds.has(bookId)) return null;
  let body = text(raw.body) ?? "";
  let spans = cleanSpans(raw.spans);
  if (raw.markdown === true && spans.length === 0) {
    const rich = markdownToRich(body);
    body = rich.text;
    spans = rich.spans;
  }
  const volumeId = text(raw.volumeId);
  const deletedAt = num(raw.deletedAt);
  return {
    id,
    bookId,
    volumeId: volumeId && volumeIds.has(volumeId) ? volumeId : null,
    title: text(raw.title)?.trim() || "Tanpa judul",
    body,
    markdown: false,
    spans,
    order: Math.round(num(raw.order)),
    createdAt: num(raw.createdAt) || fallbackTime,
    updatedAt: num(raw.updatedAt) || fallbackTime,
    deletedAt: deletedAt > 0 ? deletedAt : null,
  };
}

function fromWebBackup(root: Raw, now: number): AppData {
  const volumesByBook = new Map<string, Raw[]>();
  for (const volume of items(root.volumes)) {
    const bookId = text(volume.bookId) ?? "";
    const list = volumesByBook.get(bookId) ?? [];
    list.push(volume);
    volumesByBook.set(bookId, list);
  }
  const coverMap: Record<string, number> = { ink: 1, moss: 2, plum: 3, sun: 4 };
  const books = items(root.books)
    .map((item): Book | null => {
      const id = text(item.id)?.trim();
      if (!id) return null;
      return {
        id,
        title: text(item.title)?.trim() || "Tanpa judul",
        author: text(item.author) ?? "",
        tags: strings(item.tags),
        cover: coverMap[text(item.color) ?? ""] ?? 0,
        coverImage: text(item.coverImage) ?? "",
        volumes: (volumesByBook.get(id) ?? [])
          .sort((a, b) => num(a.order) - num(b.order))
          .map((volume) => {
            const volumeId = text(volume.id)?.trim();
            return volumeId ? { id: volumeId, title: text(volume.title) || "Bagian baru" } : null;
          })
          .filter((volume): volume is Volume => volume !== null),
        createdAt: num(item.createdAt) || now,
        updatedAt: num(item.updatedAt) || now,
        deletedAt: num(item.deletedAt) > 0 ? num(item.deletedAt) : null,
      };
    })
    .filter((book): book is Book => book !== null);
  if (books.length === 0) throw new Error("Cadangan tidak berisi buku.");
  const bookIds = new Set(books.map((book) => book.id));
  const volumeIds = new Set(books.flatMap((book) => book.volumes.map((volume) => volume.id)));

  const docs = items(root.docs);
  const markdownDocs = new Set(
    docs.filter((doc) => flag(doc.markdown)).map((doc) => text(doc.id)).filter(Boolean) as string[],
  );
  const chapters = docs
    .map((item): Chapter | null => {
      const id = text(item.id)?.trim();
      const bookId = text(item.bookId);
      if (!id || !bookId || !bookIds.has(bookId)) return null;
      const rawBody = text(item.body) ?? "";
      const rich = markdownDocs.has(id) ? markdownToRich(rawBody) : { text: rawBody, spans: [] };
      const deletedAt = num(item.deletedAt);
      const volumeId = text(item.volumeId);
      return {
        id,
        bookId,
        volumeId: volumeId && volumeIds.has(volumeId) ? volumeId : null,
        title: text(item.title)?.trim() || "Tanpa judul",
        body: rich.text,
        markdown: false,
        spans: rich.spans,
        order: Math.round(num(item.order)),
        createdAt: num(item.createdAt) || now,
        updatedAt: num(item.updatedAt) || now,
        deletedAt: deletedAt > 0 ? deletedAt : null,
      };
    })
    .filter((chapter): chapter is Chapter => chapter !== null);
  const chapterIds = new Set(chapters.map((chapter) => chapter.id));

  const snapshots = items(root.snapshots)
    .map((item): Snapshot | null => {
      const chapterId = text(item.docId);
      if (!chapterId || !chapterIds.has(chapterId)) return null;
      const rawBody = text(item.body) ?? "";
      const rich = markdownDocs.has(chapterId) ? markdownToRich(rawBody) : { text: rawBody, spans: [] };
      const reason = text(item.reason);
      return {
        id: text(item.id) || `${chapterId}-${num(item.createdAt)}`,
        chapterId,
        body: rich.text,
        title: text(item.title) ?? "",
        spans: rich.spans,
        kind: reason === "manual" ? "manual" : reason === "before-restore" ? "sebelum-pulih" : "auto",
        createdAt: num(item.createdAt) || now,
      };
    })
    .filter((snapshot): snapshot is Snapshot => snapshot !== null);

  const daily: DayStat[] = Object.entries(obj(root.stats))
    .map(([date, value]) => ({ date, words: Math.max(0, Math.round(num(value))) }))
    .filter((day) => day.words > 0)
    .sort((a, b) => a.date.localeCompare(b.date));

  const rawSettings = obj(root.settings);
  const settings = normalizeSettings({
    ...DEFAULT_SETTINGS,
    theme: rawSettings.theme === "night" ? "malam" : rawSettings.theme === "graphite" ? "grafit" : rawSettings.theme,
    fontSize: num(rawSettings.fontSize) || 19,
    lineHeight: num(rawSettings.lineHeight) || 1.75,
    font: text(rawSettings.font) ?? "serif",
    dailyGoal: num(rawSettings.dailyGoal) || 500,
    widthDp: num(rawSettings.pageWidth) || 720,
    paragraphSpacing: typeof rawSettings.paragraphSpacing === "number" ? rawSettings.paragraphSpacing / 24 : 0.6,
    rulings: flag(rawSettings.rulings),
    phrases: strings(rawSettings.phrases),
    lastDocId: null,
  });

  return {
    schema: SCHEMA_VERSION,
    books,
    chapters,
    snapshots,
    daily,
    tombstones: [],
    settings,
  };
}

/** Baca teks cadangan (Android atau web lama) menjadi AppData. */
export function parseBackup(rawText: string): AppData {
  let parsed: unknown;
  try {
    parsed = JSON.parse(rawText);
  } catch {
    throw new Error("Berkas cadangan tidak valid.");
  }
  if (!isObject(parsed)) throw new Error("Berkas cadangan tidak valid.");
  const now = Date.now();
  if (Array.isArray(parsed.chapters)) {
    const schema = num(parsed.schema);
    if (schema < 1 || schema > SCHEMA_VERSION) {
      throw new Error("Cadangan ini berasal dari versi Gydust yang lebih baru. Perbarui aplikasi dulu.");
    }
    const books = items(parsed.books)
      .map((item) => normalizeBook(item, now))
      .filter((book): book is Book => book !== null);
    if (books.length === 0 && items(parsed.chapters).length > 0) {
      throw new Error("Cadangan tidak berisi buku.");
    }
    const bookIds = new Set(books.map((book) => book.id));
    const volumeIds = new Set(books.flatMap((book) => book.volumes.map((volume) => volume.id)));
    const chapters = items(parsed.chapters)
      .map((item) => normalizeChapter(item, bookIds, volumeIds, now))
      .filter((chapter): chapter is Chapter => chapter !== null);
    const chapterIds = new Set(chapters.map((chapter) => chapter.id));
    const snapshots = items(parsed.snapshots)
      .map((item) => normalizeSnapshot(item, now))
      .filter((snapshot): snapshot is Snapshot => snapshot !== null && chapterIds.has(snapshot.chapterId));
    const daily = items(parsed.daily)
      .map((item) => ({ date: text(item.date) ?? "", words: Math.max(0, Math.round(num(item.words))) }))
      .filter((item) => /^\d{4}-\d{2}-\d{2}$/.test(item.date) && item.words > 0)
      .sort((a, b) => a.date.localeCompare(b.date));
    return {
      schema: SCHEMA_VERSION,
      books,
      chapters,
      snapshots,
      daily,
      tombstones: normalizeTombstones(parsed.tombstones, now),
      settings: normalizeSettings(parsed.settings),
    };
  }
  if (Array.isArray(parsed.docs)) return fromWebBackup(parsed, now);
  throw new Error("Berkas ini bukan cadangan Gydust.");
}

/** JSON cadangan resmi: tanpa kata sandi/token dan tanpa penanda naskah terakhir. */
export function exportJson(data: AppData): string {
  const readerLastDocId = data.settings.lastDocId?.trim() || null;
  const safe: AppData = {
    ...data,
    schema: SCHEMA_VERSION,
    tombstones: (data.tombstones ?? []).map((item) => ({ ...item })),
    settings: {
      ...data.settings,
      lastDocId: null,
      backupDocUri: "",
      sync: {
        ...data.settings.sync,
        webdavPassword: "",
        githubToken: "",
        clientId: "",
        clientSecret: "",
        accessToken: "",
        refreshToken: "",
        tokenExpiresAt: 0,
      },
    },
  };
  return JSON.stringify(readerLastDocId ? { ...safe, readerLastDocId } : safe, null, 2);
}

function activityAt(updatedAt: number, deletedAt: number | null): number {
  return Math.max(updatedAt, deletedAt ?? Number.NEGATIVE_INFINITY);
}

/** Strict newest: hapus lunak menang hanya bila deletedAt lebih baru dari tulisan sisi lain. */
function chooseBook(local: Book, remote: Book): Book {
  const localDeleted = local.deletedAt ?? null;
  const remoteDeleted = remote.deletedAt ?? null;
  if (localDeleted === null && remoteDeleted === null) {
    return remote.updatedAt > local.updatedAt ? remote : local;
  }
  if (localDeleted !== null && remoteDeleted !== null) {
    return remoteDeleted > localDeleted ? remote : local;
  }
  if (localDeleted !== null) {
    return localDeleted > remote.updatedAt ? local : remote;
  }
  return remoteDeleted! > local.updatedAt ? remote : local;
}

function mergeBooks(local: Book[], remote: Book[], volumeStones: Map<string, Tombstone> = new Map()): Book[] {
  const merged = new Map<string, Book>();
  for (const book of local) merged.set(book.id, book);
  for (const incoming of remote) {
    const current = merged.get(incoming.id);
    if (!current) {
      merged.set(incoming.id, incoming);
      continue;
    }
    const winner = chooseBook(current, incoming);
    const loser = winner === incoming ? current : incoming;
    const volumes = new Map<string, Volume>();
    for (const volume of winner.volumes) volumes.set(volume.id, volume);
    for (const volume of loser.volumes) if (!volumes.has(volume.id)) volumes.set(volume.id, volume);
    merged.set(incoming.id, { ...winner, volumes: [...volumes.values()] });
  }
  return [...merged.values()].map((book) => ({
    ...book,
    volumes: book.volumes.filter((volume) => !volumeStones.has(volume.id)),
  }));
}

function mergeSnapshots(local: Snapshot[], remote: Snapshot[], conflicts: Snapshot[] = []): Snapshot[] {
  const merged = new Map<string, Snapshot>();
  for (const snapshot of local) merged.set(snapshot.id, snapshot);
  for (const snapshot of remote) if (!merged.has(snapshot.id)) merged.set(snapshot.id, snapshot);
  for (const snapshot of conflicts) if (!merged.has(snapshot.id)) merged.set(snapshot.id, snapshot);
  const byChapter = new Map<string, Snapshot[]>();
  for (const snapshot of merged.values()) {
    const list = byChapter.get(snapshot.chapterId) ?? [];
    list.push(snapshot);
    byChapter.set(snapshot.chapterId, list);
  }
  const result: Snapshot[] = [];
  for (const list of byChapter.values()) {
    const sorted = [...list].sort((a, b) => b.createdAt - a.createdAt);
    const manual = sorted.filter((snapshot) => snapshot.kind === "manual");
    const automatic = sorted
      .filter((snapshot) => snapshot.kind !== "manual")
      .slice(0, Math.max(0, MAX_SNAPSHOTS - manual.length));
    result.push(...manual, ...automatic);
  }
  return result.sort((a, b) => b.createdAt - a.createdAt);
}

export interface MergeReport {
  newBooks: number;
  changedBooks: number;
  newChapters: number;
  changedChapters: number;
  newSnapshots: number;
  changed: boolean;
  text: string;
}

function mergeTombstones(local: Tombstone[], remote: Tombstone[], now: number): Tombstone[] {
  const merged = new Map<string, Tombstone>();
  for (const item of [...local, ...remote]) {
    if (now - item.deletedAt >= TOMBSTONE_TTL_MILLIS) continue;
    const key = `${item.kind}:${item.id}`;
    const current = merged.get(key);
    if (!current || item.deletedAt > current.deletedAt) merged.set(key, { ...item });
  }
  return [...merged.values()].sort((a, b) => a.deletedAt - b.deletedAt);
}

function mergePortableSettings(local: Settings, remote: Settings): Settings {
  if (remote.sync.portableUpdatedAt <= local.sync.portableUpdatedAt) return local;
  return {
    ...local,
    profile: { ...remote.profile },
    phrases: [...remote.phrases],
    dailyGoal: remote.dailyGoal,
    exportFont: remote.exportFont,
    sync: { ...local.sync, portableUpdatedAt: remote.sync.portableUpdatedAt },
  };
}

/** Selisih waktu ubah yang masih dianggap tipis; di bawah ini jumlah kata ikut menentukan. */
const WORD_TIE_WINDOW_MILLIS = 60_000;

function sameSpans(a: StyleSpan[], b: StyleSpan[]): boolean {
  if (a.length !== b.length) return false;
  return a.every(
    (span, index) =>
      span.start === b[index].start && span.end === b[index].end && span.style === b[index].style,
  );
}

/** Isi bab sama, tanpa melihat cap waktu ubah. Dipakai untuk tahu sisi mana yang mengubah. */
function sameChapterContent(a: Chapter, b: Chapter): boolean {
  return (
    a.title === b.title &&
    a.body === b.body &&
    a.bookId === b.bookId &&
    a.volumeId === b.volumeId &&
    a.order === b.order &&
    a.deletedAt === b.deletedAt &&
    sameSpans(a.spans, b.spans)
  );
}

function isBlankBody(chapter: Chapter): boolean {
  return chapter.body.trim().length === 0;
}

/** Waktu ubah terbaru menang; bila selisihnya di bawah 1 menit, jumlah kata lebih banyak menang. */
function chapterByTime(local: Chapter, remote: Chapter): Chapter {
  const gap = Math.abs(local.updatedAt - remote.updatedAt);
  if (gap < WORD_TIE_WINDOW_MILLIS) {
    const localWords = countWords(local.body);
    const remoteWords = countWords(remote.body);
    if (localWords !== remoteWords) return remoteWords > localWords ? remote : local;
  }
  return remote.updatedAt > local.updatedAt ? remote : local;
}

interface ChapterChoice {
  winner: Chapter;
  conflict: boolean;
}

/**
 * Pilih versi bab dan tentukan apakah ini konflik.
 *
 * 1. Isi sama: ambil cap waktu terbaru, bukan konflik.
 * 2. Salah satu di sampah: bukan konflik.
 * 3. Satu sisi kosong/bawaan: versi yang terisi menang, bukan konflik.
 * 4. Bila ada data dasar sync terakhir dan hanya satu sisi berubah: versi yang berubah menang.
 * 5. Bila keduanya berubah: waktu ubah terbaru menang, kecuali selisihnya di bawah
 *    1 menit → jumlah kata lebih banyak yang menang. Versi kalah menjadi riwayat `konflik`.
 */
function chooseChapter(local: Chapter, remote: Chapter, base: Chapter | undefined): ChapterChoice {
  if (sameChapterContent(local, remote)) {
    return { winner: chapterByTime(local, remote), conflict: false };
  }
  if (local.deletedAt !== null || remote.deletedAt !== null) {
    let winner: Chapter;
    if (local.deletedAt !== null && remote.deletedAt !== null) {
      winner = remote.deletedAt > local.deletedAt ? remote : local;
    } else if (local.deletedAt !== null) {
      winner = local.deletedAt > remote.updatedAt ? local : remote;
    } else {
      winner = remote.deletedAt! > local.updatedAt ? remote : local;
    }
    return { winner, conflict: false };
  }
  const localBlank = isBlankBody(local);
  const remoteBlank = isBlankBody(remote);
  if (localBlank || remoteBlank) {
    if (localBlank && remoteBlank) {
      return { winner: chapterByTime(local, remote), conflict: false };
    }
    return { winner: localBlank ? remote : local, conflict: false };
  }
  if (base) {
    const localChanged = !sameChapterContent(local, base);
    const remoteChanged = !sameChapterContent(remote, base);
    if (localChanged !== remoteChanged) {
      return { winner: remoteChanged ? remote : local, conflict: false };
    }
  }
  return { winner: chapterByTime(local, remote), conflict: !sameText(local, remote) };
}

/** Teks dan judul bab sama; perbedaan hanya pindah bagian atau urutan bukan konflik isi. */
function sameText(a: Chapter, b: Chapter): boolean {
  return a.title === b.title && a.body === b.body && sameSpans(a.spans, b.spans);
}

/** Hasil gabung beserta daftar konflik yang belum ditutup. */
export function mergeDataWithConflicts(
  local: AppData,
  remote: AppData,
  now: number = Date.now(),
  base: AppData | null = null,
): { data: AppData; conflicts: string[] } {
  const tombstones = mergeTombstones(local.tombstones ?? [], remote.tombstones ?? [], now);
  const bookStones = new Map(tombstones.filter((item) => item.kind === "book").map((item) => [item.id, item]));
  const chapterStones = new Map(tombstones.filter((item) => item.kind === "chapter").map((item) => [item.id, item]));
  const volumeStones = new Map(tombstones.filter((item) => item.kind === "volume").map((item) => [item.id, item]));

  const books = mergeBooks(local.books, remote.books, volumeStones).filter((book) => {
    const stone = bookStones.get(book.id);
    return !stone || stone.deletedAt < activityAt(book.updatedAt, book.deletedAt ?? null);
  });
  const bookIds = new Set(books.map((book) => book.id));
  const volumeIds = new Set(books.flatMap((book) => book.volumes.map((volume) => volume.id)));
  const chapterMap = new Map<string, Chapter>();
  for (const chapter of local.chapters) chapterMap.set(chapter.id, chapter);
  const baseChapters = new Map<string, Chapter>();
  for (const chapter of base?.chapters ?? []) baseChapters.set(chapter.id, chapter);
  const conflictSnapshots: Snapshot[] = [];
  for (const incoming of remote.chapters) {
    const current = chapterMap.get(incoming.id);
    if (!current) {
      chapterMap.set(incoming.id, incoming);
      continue;
    }
    const { winner, conflict } = chooseChapter(current, incoming, baseChapters.get(incoming.id));
    chapterMap.set(incoming.id, winner);
    if (conflict) {
      const loser = winner === current ? incoming : current;
      conflictSnapshots.push({
        id: `konflik-${incoming.id}-${loser.updatedAt}`,
        chapterId: incoming.id,
        body: loser.body,
        kind: "konflik",
        createdAt: Math.max(loser.updatedAt, winner.updatedAt),
        title: loser.title || winner.title,
        spans: loser.spans.map((span) => ({ ...span })),
      });
    }
  }
  const chapters = [...chapterMap.values()]
    .filter((chapter) => bookIds.has(chapter.bookId))
    .filter((chapter) => {
      const stone = bookStones.get(chapter.bookId);
      return !stone || stone.deletedAt < activityAt(chapter.updatedAt, chapter.deletedAt);
    })
    .filter((chapter) => {
      const stone = chapterStones.get(chapter.id);
      return !stone || stone.deletedAt < activityAt(chapter.updatedAt, chapter.deletedAt);
    })
    .map((chapter) =>
      chapter.volumeId !== null && !volumeIds.has(chapter.volumeId)
        ? { ...chapter, volumeId: null }
        : chapter,
    );
  const chapterIds = new Set(chapters.map((chapter) => chapter.id));
  const snapshots = mergeSnapshots(local.snapshots, remote.snapshots, conflictSnapshots).filter(
    (snapshot) => chapterIds.has(snapshot.chapterId),
  );

  const days = new Map<string, number>();
  for (const day of local.daily) days.set(day.date, day.words);
  for (const day of remote.daily) {
    if ((days.get(day.date) ?? 0) < day.words) days.set(day.date, day.words);
  }
  const daily = [...days.entries()]
    .map(([date, words]) => ({ date, words }))
    .sort((a, b) => a.date.localeCompare(b.date));

  const settings = mergePortableSettings(local.settings, remote.settings);
  const data: AppData = {
    schema: SCHEMA_VERSION,
    books,
    chapters,
    snapshots,
    daily,
    tombstones,
    settings: {
      ...settings,
      lastDocId:
        local.settings.lastDocId && chapterIds.has(local.settings.lastDocId)
          ? local.settings.lastDocId
          : null,
    },
  };
  return { data, conflicts: conflictSnapshots.map((item) => item.id) };
}

export function mergeData(local: AppData, remote: AppData, base: AppData | null = null): AppData {
  return mergeDataWithConflicts(local, remote, Date.now(), base).data;
}

export function mergeReport(before: AppData, after: AppData): MergeReport {
  const oldBooks = new Map(before.books.map((book) => [book.id, book]));
  const oldChapters = new Map(before.chapters.map((chapter) => [chapter.id, chapter]));
  const oldSnapshots = new Set(before.snapshots.map((snapshot) => snapshot.id));
  const newBooks = after.books.filter((book) => !oldBooks.has(book.id)).length;
  const changedBooks = after.books.filter((book) => {
    const old = oldBooks.get(book.id);
    if (!old) return false;
    return old.updatedAt !== book.updatedAt || old.deletedAt !== book.deletedAt;
  }).length;
  const newChapters = after.chapters.filter((chapter) => !oldChapters.has(chapter.id)).length;
  const changedChapters = after.chapters.filter((chapter) => {
    const old = oldChapters.get(chapter.id);
    if (!old) return false;
    return old.updatedAt !== chapter.updatedAt || old.deletedAt !== chapter.deletedAt;
  }).length;
  const newSnapshots = after.snapshots.filter((snapshot) => !oldSnapshots.has(snapshot.id)).length;
  // Penghapusan, statistik, tombstone, dan setelan portabel juga harus ikut disimpan.
  // Bila terlewat, data lokal lama terunggah lagi dan menimpa cloud.
  const removed =
    countRemoved(before.books, after.books) +
    countRemoved(before.chapters, after.chapters) +
    countRemoved(before.snapshots, after.snapshots);
  const statsChanged = dailyKey(before) !== dailyKey(after);
  const settingsChanged = portableKey(before.settings) !== portableKey(after.settings);
  const stonesChanged = stoneKey(before) !== stoneKey(after);
  const changed =
    newBooks + changedBooks + newChapters + changedChapters + newSnapshots + removed > 0 ||
    statsChanged ||
    settingsChanged ||
    stonesChanged;
  const parts: string[] = [];
  if (newBooks > 0) parts.push(`${newBooks} buku baru`);
  if (changedBooks > 0) parts.push(`${changedBooks} buku diperbarui`);
  if (newChapters > 0) parts.push(`${newChapters} bab baru`);
  if (changedChapters > 0) parts.push(`${changedChapters} bab diperbarui`);
  if (newSnapshots > 0) parts.push(`${newSnapshots} versi riwayat`);
  if (removed > 0) parts.push(`${removed} item dihapus`);
  if (statsChanged) parts.push("statistik diperbarui");
  if (settingsChanged) parts.push("setelan diperbarui");
  if (stonesChanged && parts.length === 0) parts.push("catatan hapus diperbarui");
  return {
    newBooks,
    changedBooks,
    newChapters,
    changedChapters,
    newSnapshots,
    changed,
    text: changed ? `${parts.join(", ")}.` : "Sudah sama dengan cadangan di sana.",
  };
}

function countRemoved(before: { id: string }[], after: { id: string }[]): number {
  const kept = new Set(after.map((item) => item.id));
  return before.filter((item) => !kept.has(item.id)).length;
}

function dailyKey(data: AppData): string {
  return data.daily.map((day) => `${day.date}:${day.words}`).sort().join("|");
}

function stoneKey(data: AppData): string {
  return (data.tombstones ?? []).map((item) => `${item.kind}:${item.id}:${item.deletedAt}`).sort().join("|");
}

function portableKey(settings: Settings): string {
  const { profile, phrases, dailyGoal, exportFont, sync } = settings;
  return JSON.stringify([profile, phrases, dailyGoal, exportFont, sync.portableUpdatedAt]);
}

/** Buat cadangan baru tanpa mengubah data asli. */
export function cloneData(data: AppData): AppData {
  return {
    ...data,
    books: data.books.map((book) => ({ ...book, tags: [...book.tags], volumes: book.volumes.map((volume) => ({ ...volume })) })),
    chapters: data.chapters.map((chapter) => ({ ...chapter, spans: chapter.spans.map((span) => ({ ...span })) })),
    snapshots: data.snapshots.map((snapshot) => ({ ...snapshot, spans: snapshot.spans.map((span) => ({ ...span })) })),
    daily: data.daily.map((day) => ({ ...day })),
    tombstones: (data.tombstones ?? []).map((item) => ({ ...item })),
    settings: {
      ...data.settings,
      phrases: [...data.settings.phrases],
      profile: { ...data.settings.profile },
      sync: { ...data.settings.sync },
    },
  };
}

export function newId(prefix: string): string {
  return `${prefix}-${uid()}`;
}

export { SCHEMA_VERSION };
