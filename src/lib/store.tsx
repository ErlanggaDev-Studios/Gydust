/**
 * Penyimpanan lokal Gydust untuk web (localStorage `libratamentum.v1`), dengan aksi
 * yang sama dengan GydustStore di Android: buku, bagian, bab, riwayat versi,
 * statistik harian, frasa, impor/pulihkan, dan penggabungan sinkronisasi.
 */

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import type {
  AppData,
  AuthorProfile,
  Book,
  Chapter,
  DayStat,
  Settings,
  Snapshot,
  SnapshotKind,
  Tombstone,
  StyleSpan,
  SyncSettings,
  Volume,
} from "./types";
import { MAX_SNAPSHOTS, STORAGE_KEY, emptyData } from "./defaults";
import {
  cloneData,
  exportJson,
  mergeDataWithConflicts,
  mergeReport,
  parseBackup,
  type MergeReport,
} from "./backup";
import { countWords, dayKey, uid } from "./text";
import { normalizeSpansForText } from "./richtext";
import type { ImportChapter } from "./import/types";
import { ImportError } from "./import/types";
import { cleanBookTitle, normalizeChapters } from "./import/plain";
import { seedData } from "./seed";
import { toast } from "./toast";
import { cleanupLegacyDropboxTokens } from "./tokens";

export interface BookUndo {
  book: Book;
  chapters: Chapter[];
  snapshots: Snapshot[];
}

export interface ReplaceUndo {
  before: Array<{ id: string; body: string; spans: StyleSpan[]; updatedAt: number }>;
  snapshotIds: string[];
}

export interface BookInput {
  title: string;
  author: string;
  tags: string[];
  cover: number;
  coverImage?: string;
  coverSource?: string;
}

export interface ImportInput {
  title: string;
  author: string;
  coverImage?: string;
  coverSource?: string;
  chapters: ImportChapter[];
}

export interface ReplaceInput {
  chapterId: string;
  body: string;
  spans: StyleSpan[];
  count: number;
}

export interface StoreValue {
  data: AppData;
  /** Data terbaru langsung dari ref, aman dipakai di dalam fungsi async. */
  getData: () => AppData;
  saveStatus: "saved" | "saving";
  createBook: (input: BookInput) => string;
  importBook: (input: ImportInput) => string;
  appendImportedChapters: (bookId: string, chapters: ImportChapter[]) => number;
  updateBook: (id: string, input: BookInput) => void;
  setBookCover: (id: string, dataUrl: string, source?: string) => void;
  removeBookCover: (id: string) => void;
  deleteBook: (id: string) => BookUndo | null;
  restoreBook: (undo: BookUndo) => void;
  restoreBookById: (id: string) => void;
  purgeBook: (id: string) => void;
  addVolume: (bookId: string, title: string) => void;
  renameVolume: (bookId: string, volumeId: string, title: string) => void;
  deleteVolume: (bookId: string, volumeId: string) => void;
  moveVolume: (bookId: string, volumeId: string, direction: -1 | 1) => void;
  addChapter: (bookId: string, volumeId: string | null, title: string) => string;
  updateChapterTitle: (id: string, title: string) => void;
  updateChapterBody: (id: string, body: string, spans: StyleSpan[]) => void;
  moveChapter: (chapterId: string, direction: -1 | 1) => void;
  moveChapterToVolume: (chapterId: string, volumeId: string | null) => void;
  moveChapterToBook: (chapterId: string, targetBookId: string) => void;
  duplicateChapter: (chapterId: string) => string | null;
  deleteChapter: (chapterId: string) => void;
  restoreChapter: (chapterId: string) => void;
  purgeChapter: (chapterId: string) => void;
  emptyTrash: () => void;
  openChapter: (chapterId: string) => void;
  snapshotIfChanged: (chapterId: string, kind: SnapshotKind) => string | null;
  manualSnapshot: (chapterId: string) => void;
  restoreSnapshot: (snapshotId: string) => void;
  replaceAll: (replacements: ReplaceInput[]) => number;
  undoReplace: () => boolean;
  updateSettings: (patch: Partial<Settings> | ((settings: Settings) => Settings)) => void;
  updateSync: (patch: Partial<SyncSettings>) => void;
  updateProfile: (patch: Partial<AuthorProfile>) => void;
  addPhrase: (phrase: string) => boolean;
  removePhrase: (phrase: string) => void;
  importData: (text: string) => void;
  applySync: (text: string) => MergeReport;
  isFromSync: (snapshot: AppData) => boolean;
  saveSyncBase: (data: AppData) => void;
  conflicts: WebConflict[];
  dismissConflicts: (id?: string) => void;
  resetAll: () => void;
  authorFor: (book: Book) => string;
}

/** Konflik bab yang belum ditutup pengguna. Disimpan terpisah dari data naskah dan tidak ikut sinkron. */
export interface WebConflict {
  id: string;
  chapterId: string;
  title: string;
  at: number;
}

const CONFLICTS_KEY = "libratamentum.konflik";
/** Data dasar sinkron terakhir: salinan berkas cloud saat terakhir dibaca, hanya di perangkat ini. */
const SYNC_BASE_KEY = "libratamentum.syncbase";

function loadSyncBase(): AppData | null {
  try {
    const raw = window.localStorage.getItem(SYNC_BASE_KEY);
    if (!raw) return null;
    return parseBackup(raw);
  } catch {
    return null;
  }
}

function saveSyncBase(data: AppData): void {
  try {
    window.localStorage.setItem(SYNC_BASE_KEY, exportJson(data));
  } catch {
    // Abaikan: data dasar hanya membantu aturan gabung, bukan data naskah.
  }
}

function loadConflicts(): WebConflict[] {
  try {
    const raw = window.localStorage.getItem(CONFLICTS_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw) as unknown;
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(
      (item): item is WebConflict =>
        typeof item === "object" &&
        item !== null &&
        typeof (item as WebConflict).id === "string" &&
        typeof (item as WebConflict).chapterId === "string",
    );
  } catch {
    return [];
  }
}

function saveConflicts(items: WebConflict[]): void {
  try {
    if (items.length === 0) window.localStorage.removeItem(CONFLICTS_KEY);
    else window.localStorage.setItem(CONFLICTS_KEY, JSON.stringify(items));
  } catch {
    // Abaikan: penyimpanan penuh atau token diblokir.
  }
}

const StoreContext = createContext<StoreValue | null>(null);

function loadInitial(): AppData {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (raw) return parseBackup(raw);
  } catch {
    // Data rusak atau format lama yang tidak terbaca: mulai dari data contoh.
  }
  return seedData();
}

function spansEqual(a: StyleSpan[], b: StyleSpan[]): boolean {
  if (a.length !== b.length) return false;
  return a.every(
    (span, index) =>
      span.start === b[index].start && span.end === b[index].end && span.style === b[index].style,
  );
}

function capSnapshots(list: Snapshot[]): Snapshot[] {
  const sorted = [...list].sort((a, b) => b.createdAt - a.createdAt);
  const manual = sorted.filter((snapshot) => snapshot.kind === "manual");
  const automatic = sorted
    .filter((snapshot) => snapshot.kind !== "manual")
    .slice(0, Math.max(0, MAX_SNAPSHOTS - manual.length));
  return [...manual, ...automatic];
}

function visibleChapters(data: AppData, bookId: string): Chapter[] {
  const book = data.books.find((item) => item.id === bookId);
  if (!book || book.deletedAt !== null) return [];
  const active = data.chapters.filter((chapter) => chapter.bookId === bookId && chapter.deletedAt === null);
  const byOrder = (a: Chapter, b: Chapter) => a.order - b.order || a.createdAt - b.createdAt;
  const result: Chapter[] = [];
  for (const volume of book.volumes) {
    result.push(...active.filter((chapter) => chapter.volumeId === volume.id).sort(byOrder));
  }
  result.push(...active.filter((chapter) => chapter.volumeId === null).sort(byOrder));
  return result;
}

function nextOrder(data: AppData, bookId: string): number {
  const orders = data.chapters.filter((chapter) => chapter.bookId === bookId).map((chapter) => chapter.order);
  return orders.length === 0 ? 0 : Math.max(...orders) + 1;
}

function addDaily(daily: DayStat[], delta: number): DayStat[] {
  if (delta <= 0) return daily;
  const key = dayKey();
  const existing = daily.find((day) => day.date === key);
  if (existing) {
    return daily.map((day) => (day.date === key ? { ...day, words: day.words + delta } : day));
  }
  return [...daily, { date: key, words: delta }].sort((a, b) => a.date.localeCompare(b.date));
}

/** Tombstone hidup (90 hari) untuk buku atau bab, dengan id yang sama diganti yang terbaru. */
function withTombstone(
  tombstones: Tombstone[],
  id: string,
  kind: Tombstone["kind"],
  at: number,
): Tombstone[] {
  return [
    ...tombstones.filter((item) => !(item.id === id && item.kind === kind)),
    { id, kind, deletedAt: at },
  ];
}

export function StoreProvider({ children }: { children: ReactNode }) {
  const [data, setData] = useState<AppData>(() => loadInitial());
  const [saveStatus, setSaveStatus] = useState<"saved" | "saving">("saved");
  const [conflicts, setConflicts] = useState<WebConflict[]>(() => loadConflicts());
  const dataRef = useRef(data);
  dataRef.current = data;
  const replaceUndoRef = useRef<ReplaceUndo | null>(null);
  const lastSyncDataRef = useRef<AppData | null>(null);
  const firstSave = useRef(true);

  const saveNow = useCallback((next: AppData) => {
    dataRef.current = next;
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
      setSaveStatus("saved");
    } catch {
      setSaveStatus("saved");
      toast("Penyimpanan peramban penuh. Ekspor cadangan JSON sekarang.", "danger");
    }
  }, []);

  const commit = useCallback((next: AppData) => {
    dataRef.current = next;
    setData(next);
  }, []);

  useEffect(() => {
    void cleanupLegacyDropboxTokens();
  }, []);

  useEffect(() => {
    if (firstSave.current) {
      firstSave.current = false;
      saveNow(dataRef.current);
      return;
    }
    setSaveStatus("saving");
    const timer = window.setTimeout(() => saveNow(dataRef.current), 400);
    return () => window.clearTimeout(timer);
  }, [data, saveNow]);

  useEffect(() => {
    const flush = () => {
      try {
        window.localStorage.setItem(STORAGE_KEY, JSON.stringify(dataRef.current));
      } catch {
        // Abaikan saat halaman ditutup.
      }
    };
    const onVisibility = () => {
      if (document.visibilityState === "hidden") flush();
    };
    window.addEventListener("pagehide", flush);
    document.addEventListener("visibilitychange", onVisibility);
    return () => {
      window.removeEventListener("pagehide", flush);
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, []);

  const addSnapshotTo = useCallback(
    (draft: AppData, chapter: Chapter, kind: SnapshotKind): string => {
      const snapshot: Snapshot = {
        id: `s-${uid()}`,
        chapterId: chapter.id,
        body: chapter.body,
        kind,
        createdAt: Date.now(),
        title: chapter.title,
        spans: chapter.spans.map((span) => ({ ...span })),
      };
      const others = draft.snapshots.filter((item) => item.chapterId !== chapter.id);
      const mine = capSnapshots([...draft.snapshots.filter((item) => item.chapterId === chapter.id), snapshot]);
      draft.snapshots = [...others, ...mine];
      return snapshot.id;
    },
    [],
  );

  const snapshotIfChanged = useCallback(
    (chapterId: string, kind: SnapshotKind): string | null => {
      const current = dataRef.current;
      const chapter = current.chapters.find((item) => item.id === chapterId);
      if (!chapter) return null;
      const latest = current.snapshots
        .filter((item) => item.chapterId === chapterId)
        .sort((a, b) => b.createdAt - a.createdAt)[0];
      if (latest && latest.body === chapter.body && spansEqual(latest.spans, chapter.spans)) return null;
      const draft = cloneData(current);
      const target = draft.chapters.find((item) => item.id === chapterId);
      if (!target) return null;
      const id = addSnapshotTo(draft, target, kind);
      commit(draft);
      return id;
    },
    [addSnapshotTo, commit],
  );

  const createBook = useCallback(
    (input: BookInput): string => {
      const now = Date.now();
      const id = `b-${uid()}`;
      const book: Book = {
        id,
        title: input.title.trim() || "Tanpa judul",
        author: input.author.trim(),
        tags: input.tags,
        cover: Math.min(4, Math.max(0, input.cover)),
        coverImage: input.coverImage ?? "",
        coverSource: input.coverSource,
        volumes: [],
        createdAt: now,
        updatedAt: now,
        deletedAt: null,
      };
      commit({ ...dataRef.current, books: [...dataRef.current.books, book] });
      return id;
    },
    [commit],
  );

  const importBook = useCallback(
    (input: ImportInput): string => {
      const chapters = normalizeChapters(input.chapters);
      if (chapters.length === 0 || !chapters.some((chapter) => chapter.body.trim().length > 0)) {
        throw new ImportError("Berkas kosong — tidak ada teks yang bisa diimpor.");
      }
      const draft = cloneData(dataRef.current);
      const now = Date.now();
      const id = `b-${uid()}`;
      const book: Book = {
        id,
        title: cleanBookTitle(input.title),
        author: input.author.trim(),
        tags: [],
        cover: 0,
        coverImage: input.coverImage ?? "",
        coverSource: input.coverSource,
        volumes: [],
        createdAt: now,
        updatedAt: now,
        deletedAt: null,
      };
      const added: Chapter[] = chapters.map((chapter, index) => ({
        id: `c-${uid()}`,
        bookId: id,
        volumeId: null,
        title: chapter.title,
        body: chapter.body,
        markdown: false,
        spans: chapter.spans,
        order: index,
        createdAt: now,
        updatedAt: now,
        deletedAt: null,
      }));
      draft.books.push(book);
      draft.chapters.push(...added);
      draft.settings.lastDocId = added[0].id;
      commit(draft);
      return id;
    },
    [commit],
  );

  const appendImportedChapters = useCallback(
    (bookId: string, chapters: ImportChapter[]): number => {
      const draft = cloneData(dataRef.current);
      const book = draft.books.find((item) => item.id === bookId && item.deletedAt === null);
      if (!book) throw new ImportError("Buku tujuan tidak ditemukan.");
      const normalized = normalizeChapters(chapters);
      if (normalized.length === 0 || !normalized.some((chapter) => chapter.body.trim().length > 0)) {
        throw new ImportError("Berkas kosong — tidak ada teks yang bisa diimpor.");
      }
      const now = Date.now();
      let order = nextOrder(draft, bookId);
      const added: Chapter[] = normalized.map((chapter) => ({
        id: `c-${uid()}`,
        bookId,
        volumeId: null,
        title: chapter.title,
        body: chapter.body,
        markdown: false,
        spans: chapter.spans,
        order: order++,
        createdAt: now,
        updatedAt: now,
        deletedAt: null,
      }));
      draft.chapters.push(...added);
      touchBook(draft, bookId);
      commit(draft);
      return added.length;
    },
    [commit],
  );

  const updateBook = useCallback(
    (id: string, input: BookInput) => {
      const now = Date.now();
      const current = dataRef.current;
      commit({
        ...current,
        books: current.books.map((book) =>
          book.id === id
            ? {
                ...book,
                title: input.title.trim() || "Tanpa judul",
                author: input.author.trim(),
                tags: input.tags,
                cover: Math.min(4, Math.max(0, input.cover)),
                coverImage: input.coverImage ?? book.coverImage,
                coverSource: input.coverSource ?? book.coverSource,
                updatedAt: now,
              }
            : book,
        ),
      });
    },
    [commit],
  );

  const setBookCover = useCallback(
    (id: string, dataUrl: string, source?: string) => {
      const now = Date.now();
      const current = dataRef.current;
      commit({
        ...current,
        books: current.books.map((book) =>
          book.id === id
            ? { ...book, coverImage: dataUrl, coverSource: source ?? book.coverSource, updatedAt: now }
            : book,
        ),
      });
    },
    [commit],
  );

  const removeBookCover = useCallback(
    (id: string) => {
      const now = Date.now();
      const current = dataRef.current;
      commit({
        ...current,
        books: current.books.map((book) =>
          book.id === id ? { ...book, coverImage: "", coverSource: undefined, updatedAt: now } : book,
        ),
      });
    },
    [commit],
  );

  /** Pindahkan buku beserta bab dan riwayatnya ke Sampah (hapus lunak). */
  const deleteBook = useCallback(
    (id: string): BookUndo | null => {
      const current = dataRef.current;
      const book = current.books.find((item) => item.id === id && item.deletedAt === null);
      if (!book) return null;
      const chapters = current.chapters.filter((chapter) => chapter.bookId === id);
      const chapterIds = new Set(chapters.map((chapter) => chapter.id));
      const snapshots = current.snapshots.filter((snapshot) => chapterIds.has(snapshot.chapterId));
      const lastDocId =
        current.settings.lastDocId && chapterIds.has(current.settings.lastDocId)
          ? null
          : current.settings.lastDocId;
      const deletedBook: Book = { ...book, deletedAt: Date.now() };
      commit({
        ...current,
        books: current.books.map((item) => (item.id === id ? deletedBook : item)),
        tombstones: (current.tombstones ?? []).filter(
          (item) =>
            !(item.kind === "book" && item.id === id) &&
            !(item.kind === "chapter" && chapterIds.has(item.id)),
        ),
        settings: { ...current.settings, lastDocId },
      });
      return { book: deletedBook, chapters, snapshots };
    },
    [commit],
  );

  /** Pulihkan buku dari Sampah; cap waktu baru membuatnya menang atas tombstone lama. */
  const restoreBookById = useCallback(
    (id: string) => {
      const current = dataRef.current;
      if (!current.books.some((book) => book.id === id && book.deletedAt !== null)) return;
      const now = Date.now();
      const chapterIds = new Set(
        current.chapters.filter((chapter) => chapter.bookId === id).map((chapter) => chapter.id),
      );
      commit({
        ...current,
        books: current.books.map((book) =>
          book.id === id ? { ...book, deletedAt: null, updatedAt: now } : book,
        ),
        tombstones: (current.tombstones ?? []).filter(
          (item) =>
            !(item.kind === "book" && item.id === id) &&
            !(item.kind === "chapter" && chapterIds.has(item.id)),
        ),
      });
    },
    [commit],
  );

  const restoreBook = useCallback(
    (undo: BookUndo) => {
      restoreBookById(undo.book.id);
    },
    [restoreBookById],
  );

  /** Hapus permanen buku, bab, dan riwayatnya dari Sampah. */
  const purgeBook = useCallback(
    (id: string) => {
      const current = dataRef.current;
      if (!current.books.some((book) => book.id === id)) return;
      const now = Date.now();
      const chapterIds = new Set(
        current.chapters.filter((chapter) => chapter.bookId === id).map((chapter) => chapter.id),
      );
      let tombstones = (current.tombstones ?? []).filter(
        (item) =>
          !(item.kind === "book" && item.id === id) &&
          !(item.kind === "chapter" && chapterIds.has(item.id)),
      );
      for (const chapterId of chapterIds) {
        tombstones = withTombstone(tombstones, chapterId, "chapter", now);
      }
      tombstones = withTombstone(tombstones, id, "book", now);
      commit({
        ...current,
        books: current.books.filter((book) => book.id !== id),
        chapters: current.chapters.filter((chapter) => chapter.bookId !== id),
        snapshots: current.snapshots.filter((snapshot) => !chapterIds.has(snapshot.chapterId)),
        tombstones,
        settings: {
          ...current.settings,
          lastDocId:
            current.settings.lastDocId && chapterIds.has(current.settings.lastDocId)
              ? null
              : current.settings.lastDocId,
        },
      });
    },
    [commit],
  );

  const touchBook = (draft: AppData, bookId: string) => {
    const now = Date.now();
    draft.books = draft.books.map((book) => (book.id === bookId ? { ...book, updatedAt: now } : book));
  };

  const addVolume = useCallback(
    (bookId: string, title: string) => {
      const draft = cloneData(dataRef.current);
      const book = draft.books.find((item) => item.id === bookId);
      if (!book) return;
      const volume: Volume = { id: `v-${uid()}`, title: title.trim() || "Bagian baru" };
      book.volumes.push(volume);
      touchBook(draft, bookId);
      commit(draft);
    },
    [commit],
  );

  const renameVolume = useCallback(
    (bookId: string, volumeId: string, title: string) => {
      const draft = cloneData(dataRef.current);
      const book = draft.books.find((item) => item.id === bookId);
      if (!book) return;
      book.volumes = book.volumes.map((volume) =>
        volume.id === volumeId ? { ...volume, title: title.trim() || "Bagian baru" } : volume,
      );
      touchBook(draft, bookId);
      commit(draft);
    },
    [commit],
  );

  const deleteVolume = useCallback(
    (bookId: string, volumeId: string) => {
      const draft = cloneData(dataRef.current);
      const book = draft.books.find((item) => item.id === bookId);
      if (!book) return;
      const now = Date.now();
      book.volumes = book.volumes.filter((volume) => volume.id !== volumeId);
      draft.chapters = draft.chapters.map((chapter) =>
        chapter.bookId === bookId && chapter.volumeId === volumeId
          ? { ...chapter, volumeId: null, updatedAt: now }
          : chapter,
      );
      draft.tombstones = withTombstone(draft.tombstones ?? [], volumeId, "volume", now);
      touchBook(draft, bookId);
      commit(draft);
    },
    [commit],
  );

  const moveVolume = useCallback(
    (bookId: string, volumeId: string, direction: -1 | 1) => {
      const draft = cloneData(dataRef.current);
      const book = draft.books.find((item) => item.id === bookId);
      if (!book) return;
      const index = book.volumes.findIndex((volume) => volume.id === volumeId);
      const target = index + direction;
      if (index < 0 || target < 0 || target >= book.volumes.length) return;
      const copy = [...book.volumes];
      [copy[index], copy[target]] = [copy[target], copy[index]];
      book.volumes = copy;
      touchBook(draft, bookId);
      commit(draft);
    },
    [commit],
  );

  const addChapter = useCallback(
    (bookId: string, volumeId: string | null, title: string): string => {
      const draft = cloneData(dataRef.current);
      if (!draft.books.some((book) => book.id === bookId && book.deletedAt === null)) return "";
      const now = Date.now();
      const id = `c-${uid()}`;
      const chapter: Chapter = {
        id,
        bookId,
        volumeId,
        title: title.trim() || "Bab tanpa judul",
        body: "",
        markdown: false,
        spans: [],
        order: nextOrder(draft, bookId),
        createdAt: now,
        updatedAt: now,
        deletedAt: null,
      };
      draft.chapters.push(chapter);
      draft.settings.lastDocId = id;
      touchBook(draft, bookId);
      commit(draft);
      return id;
    },
    [commit],
  );

  const updateChapterTitle = useCallback(
    (id: string, title: string) => {
      const draft = cloneData(dataRef.current);
      const chapter = draft.chapters.find((item) => item.id === id);
      if (!chapter) return;
      chapter.title = title.trim() || "Bab tanpa judul";
      chapter.updatedAt = Date.now();
      touchBook(draft, chapter.bookId);
      commit(draft);
    },
    [commit],
  );

  const updateChapterBody = useCallback(
    (id: string, body: string, spans: StyleSpan[]) => {
      const draft = cloneData(dataRef.current);
      const chapter = draft.chapters.find((item) => item.id === id);
      if (!chapter) return;
      const delta = Math.max(0, countWords(body) - countWords(chapter.body));
      chapter.body = body;
      chapter.spans = normalizeSpansForText(spans, body);
      chapter.updatedAt = Date.now();
      draft.daily = addDaily(draft.daily, delta);
      touchBook(draft, chapter.bookId);
      commit(draft);
    },
    [commit],
  );

  const moveChapter = useCallback(
    (chapterId: string, direction: -1 | 1) => {
      const draft = cloneData(dataRef.current);
      const chapter = draft.chapters.find((item) => item.id === chapterId);
      if (!chapter) return;
      const list = visibleChapters(draft, chapter.bookId);
      const index = list.findIndex((item) => item.id === chapterId);
      const target = index + direction;
      if (index < 0 || target < 0 || target >= list.length) return;
      const now = Date.now();
      [list[index], list[target]] = [list[target], list[index]];
      list.forEach((item, position) => {
        const targetChapter = draft.chapters.find((entry) => entry.id === item.id);
        if (targetChapter && targetChapter.order !== position) {
          targetChapter.order = position;
          targetChapter.updatedAt = now;
        }
      });
      const deleted = draft.chapters.filter(
        (item) => item.bookId === chapter.bookId && item.deletedAt !== null,
      );
      deleted.forEach((item, position) => {
        const nextOrder = list.length + position;
        if (item.order !== nextOrder) {
          item.order = nextOrder;
          item.updatedAt = now;
        }
      });
      touchBook(draft, chapter.bookId);
      commit(draft);
    },
    [commit],
  );

  const moveChapterToVolume = useCallback(
    (chapterId: string, volumeId: string | null) => {
      const draft = cloneData(dataRef.current);
      const chapter = draft.chapters.find((item) => item.id === chapterId);
      if (!chapter) return;
      chapter.volumeId = volumeId;
      chapter.order = nextOrder(draft, chapter.bookId);
      chapter.updatedAt = Date.now();
      touchBook(draft, chapter.bookId);
      commit(draft);
    },
    [commit],
  );

  const moveChapterToBook = useCallback(
    (chapterId: string, targetBookId: string) => {
      const draft = cloneData(dataRef.current);
      const chapter = draft.chapters.find((item) => item.id === chapterId);
      if (!chapter || chapter.bookId === targetBookId) return;
      const target = draft.books.find((book) => book.id === targetBookId && book.deletedAt === null);
      if (!target) return;
      const sourceBookId = chapter.bookId;
      chapter.bookId = targetBookId;
      chapter.volumeId = null;
      chapter.order = nextOrder(draft, targetBookId);
      chapter.updatedAt = Date.now();
      touchBook(draft, sourceBookId);
      touchBook(draft, targetBookId);
      commit(draft);
    },
    [commit],
  );

  const duplicateChapter = useCallback(
    (chapterId: string): string | null => {
      const draft = cloneData(dataRef.current);
      const chapter = draft.chapters.find((item) => item.id === chapterId);
      if (!chapter) return null;
      const now = Date.now();
      const id = `c-${uid()}`;
      const copy: Chapter = {
        ...chapter,
        id,
        title: `${chapter.title} (salinan)`,
        spans: chapter.spans.map((span) => ({ ...span })),
        order: nextOrder(draft, chapter.bookId),
        createdAt: now,
        updatedAt: now,
        deletedAt: null,
      };
      draft.chapters.push(copy);
      touchBook(draft, chapter.bookId);
      commit(draft);
      return id;
    },
    [commit],
  );

  const deleteChapter = useCallback(
    (chapterId: string) => {
      const draft = cloneData(dataRef.current);
      const chapter = draft.chapters.find((item) => item.id === chapterId);
      if (!chapter) return;
      if (!draft.books.some((book) => book.id === chapter.bookId && book.deletedAt === null)) return;
      chapter.deletedAt = Date.now();
      chapter.updatedAt = Date.now();
      if (draft.settings.lastDocId === chapterId) draft.settings.lastDocId = null;
      touchBook(draft, chapter.bookId);
      commit(draft);
    },
    [commit],
  );

  const restoreChapter = useCallback(
    (chapterId: string) => {
      const draft = cloneData(dataRef.current);
      const chapter = draft.chapters.find((item) => item.id === chapterId);
      if (!chapter) return;
      if (!draft.books.some((book) => book.id === chapter.bookId && book.deletedAt === null)) return;
      chapter.deletedAt = null;
      chapter.updatedAt = Date.now();
      draft.tombstones = (draft.tombstones ?? []).filter(
        (item) => !(item.kind === "chapter" && item.id === chapterId),
      );
      touchBook(draft, chapter.bookId);
      commit(draft);
    },
    [commit],
  );

  const purgeChapter = useCallback(
    (chapterId: string) => {
      const draft = cloneData(dataRef.current);
      draft.chapters = draft.chapters.filter((chapter) => chapter.id !== chapterId);
      draft.snapshots = draft.snapshots.filter((snapshot) => snapshot.chapterId !== chapterId);
      draft.tombstones = withTombstone(draft.tombstones ?? [], chapterId, "chapter", Date.now());
      if (draft.settings.lastDocId === chapterId) draft.settings.lastDocId = null;
      commit(draft);
    },
    [commit],
  );

  const emptyTrash = useCallback(() => {
    const draft = cloneData(dataRef.current);
    const now = Date.now();
    const deletedBooks = draft.books.filter((book) => book.deletedAt !== null);
    const deletedBookIds = new Set(deletedBooks.map((book) => book.id));
    const removed = new Set(
      draft.chapters
        .filter((chapter) => chapter.deletedAt !== null || deletedBookIds.has(chapter.bookId))
        .map((chapter) => chapter.id),
    );
    if (deletedBookIds.size === 0 && removed.size === 0) return;
    draft.books = draft.books.filter((book) => !deletedBookIds.has(book.id));
    draft.chapters = draft.chapters.filter((chapter) => !removed.has(chapter.id));
    draft.snapshots = draft.snapshots.filter((snapshot) => !removed.has(snapshot.chapterId));
    let tombstones = (draft.tombstones ?? []).filter(
      (item) =>
        !(item.kind === "book" && deletedBookIds.has(item.id)) &&
        !(item.kind === "chapter" && removed.has(item.id)),
    );
    for (const id of removed) tombstones = withTombstone(tombstones, id, "chapter", now);
    for (const id of deletedBookIds) tombstones = withTombstone(tombstones, id, "book", now);
    draft.tombstones = tombstones;
    if (draft.settings.lastDocId && removed.has(draft.settings.lastDocId)) {
      draft.settings.lastDocId = null;
    }
    commit(draft);
  }, [commit]);

  const openChapter = useCallback(
    (chapterId: string) => {
      snapshotIfChanged(chapterId, "auto");
      const current = dataRef.current;
      if (!current.chapters.some((chapter) => chapter.id === chapterId)) return;
      if (current.settings.lastDocId === chapterId) return;
      commit({ ...current, settings: { ...current.settings, lastDocId: chapterId } });
    },
    [commit, snapshotIfChanged],
  );

  const manualSnapshot = useCallback(
    (chapterId: string) => {
      const draft = cloneData(dataRef.current);
      const chapter = draft.chapters.find((item) => item.id === chapterId);
      if (!chapter) return;
      addSnapshotTo(draft, chapter, "manual");
      commit(draft);
    },
    [addSnapshotTo, commit],
  );

  const restoreSnapshot = useCallback(
    (snapshotId: string) => {
      const current = dataRef.current;
      const snapshot = current.snapshots.find((item) => item.id === snapshotId);
      if (!snapshot) return;
      const chapter = current.chapters.find((item) => item.id === snapshot.chapterId);
      if (!chapter) return;
      const draft = cloneData(current);
      const target = draft.chapters.find((item) => item.id === chapter.id);
      if (!target) return;
      const latest = draft.snapshots
        .filter((item) => item.chapterId === target.id)
        .sort((a, b) => b.createdAt - a.createdAt)[0];
      if (!latest || latest.body !== target.body || !spansEqual(latest.spans, target.spans)) {
        addSnapshotTo(draft, target, "sebelum-pulih");
      }
      target.body = snapshot.body;
      target.spans = snapshot.spans.map((span) => ({ ...span }));
      if (snapshot.title.trim()) target.title = snapshot.title;
      target.updatedAt = Date.now();
      touchBook(draft, target.bookId);
      commit(draft);
    },
    [addSnapshotTo, commit],
  );

  const replaceAll = useCallback(
    (replacements: ReplaceInput[]): number => {
      if (replacements.length === 0) return 0;
      const draft = cloneData(dataRef.current);
      const before: ReplaceUndo["before"] = [];
      const snapshotIds: string[] = [];
      let total = 0;
      for (const replacement of replacements) {
        const chapter = draft.chapters.find((item) => item.id === replacement.chapterId);
        if (!chapter) continue;
        const latest = draft.snapshots
          .filter((item) => item.chapterId === chapter.id)
          .sort((a, b) => b.createdAt - a.createdAt)[0];
        if (!latest || latest.body !== chapter.body || !spansEqual(latest.spans, chapter.spans)) {
          snapshotIds.push(addSnapshotTo(draft, chapter, "sebelum-ganti"));
        }
        before.push({
          id: chapter.id,
          body: chapter.body,
          spans: chapter.spans.map((span) => ({ ...span })),
          updatedAt: chapter.updatedAt,
        });
        const delta = Math.max(0, countWords(replacement.body) - countWords(chapter.body));
        chapter.body = replacement.body;
        chapter.spans = normalizeSpansForText(replacement.spans, replacement.body);
        chapter.updatedAt = Date.now();
        draft.daily = addDaily(draft.daily, delta);
        touchBook(draft, chapter.bookId);
        total += replacement.count;
      }
      replaceUndoRef.current = { before, snapshotIds };
      commit(draft);
      return total;
    },
    [addSnapshotTo, commit],
  );

  const undoReplace = useCallback((): boolean => {
    const undo = replaceUndoRef.current;
    if (!undo) return false;
    replaceUndoRef.current = null;
    const draft = cloneData(dataRef.current);
    for (const item of undo.before) {
      const chapter = draft.chapters.find((entry) => entry.id === item.id);
      if (!chapter) continue;
      chapter.body = item.body;
      chapter.spans = item.spans.map((span) => ({ ...span }));
      chapter.updatedAt = item.updatedAt;
    }
    const removeIds = new Set(undo.snapshotIds);
    draft.snapshots = draft.snapshots.filter((snapshot) => !removeIds.has(snapshot.id));
    commit(draft);
    return true;
  }, [commit]);

  const updateSettings = useCallback(
    (patch: Partial<Settings> | ((settings: Settings) => Settings)) => {
      const current = dataRef.current;
      const next =
        typeof patch === "function"
          ? patch(current.settings)
          : { ...current.settings, ...patch };
      const phrasesChanged =
        next.phrases.length !== current.settings.phrases.length ||
        next.phrases.some((item, index) => item !== current.settings.phrases[index]);
      const portableChanged =
        next.dailyGoal !== current.settings.dailyGoal ||
        next.exportFont !== current.settings.exportFont ||
        phrasesChanged;
      const settings = portableChanged
        ? { ...next, sync: { ...next.sync, portableUpdatedAt: Date.now() } }
        : next;
      commit({ ...current, settings });
    },
    [commit],
  );

  const updateSync = useCallback(
    (patch: Partial<SyncSettings>) => {
      const current = dataRef.current;
      const sync = { ...current.settings.sync, ...patch };
      // Token OAuth lama (Dropbox) tidak boleh tertinggal saat penyedia lain dipakai.
      if (sync.provider !== "dropbox") {
        sync.accessToken = "";
        sync.refreshToken = "";
        sync.tokenExpiresAt = 0;
      }
      commit({ ...current, settings: { ...current.settings, sync } });
    },
    [commit],
  );

  const updateProfile = useCallback(
    (patch: Partial<AuthorProfile>) => {
      const current = dataRef.current;
      commit({
        ...current,
        settings: {
          ...current.settings,
          profile: { ...current.settings.profile, ...patch },
          sync: { ...current.settings.sync, portableUpdatedAt: Date.now() },
        },
      });
    },
    [commit],
  );

  const addPhrase = useCallback(
    (phrase: string): boolean => {
      const value = phrase.trim();
      if (!value) return false;
      const current = dataRef.current;
      if (current.settings.phrases.includes(value) || current.settings.phrases.length >= 20) return false;
      commit({
        ...current,
        settings: {
          ...current.settings,
          phrases: [...current.settings.phrases, value],
          sync: { ...current.settings.sync, portableUpdatedAt: Date.now() },
        },
      });
      return true;
    },
    [commit],
  );

  const removePhrase = useCallback(
    (phrase: string) => {
      const current = dataRef.current;
      const nextPhrases = current.settings.phrases.filter((item) => item !== phrase);
      if (nextPhrases.length === current.settings.phrases.length) return;
      commit({
        ...current,
        settings: {
          ...current.settings,
          phrases: nextPhrases,
          sync: { ...current.settings.sync, portableUpdatedAt: Date.now() },
        },
      });
    },
    [commit],
  );

  const importData = useCallback(
    (text: string) => {
      const parsed = parseBackup(text);
      saveNow(parsed);
      commit(parsed);
    },
    [commit, saveNow],
  );

  const applySync = useCallback(
    (text: string): MergeReport => {
      const remote = parseBackup(text);
      const local = dataRef.current;
      const base = loadSyncBase();
      const { data: merged, conflicts: found } = mergeDataWithConflicts(local, remote, Date.now(), base);
      const report = mergeReport(local, merged);
      // Simpan keadaan cloud yang baru dibaca sebagai data dasar untuk gabung berikutnya.
      saveSyncBase(remote);
      if (report.changed || found.length > 0) {
        lastSyncDataRef.current = merged;
        saveNow(merged);
        commit(merged);
      }
      if (found.length > 0) {
        const titles = new Map(merged.chapters.map((chapter) => [chapter.id, chapter.title]));
        const at = Date.now();
        setConflicts((previous) => {
          const added: WebConflict[] = found.map((id) => {
            const chapterId = id.replace(/^konflik-/, "").replace(/-\d+$/, "");
            return { id, chapterId, title: titles.get(chapterId) ?? "", at };
          });
          const mergedList = [...previous, ...added].filter(
            (item, index, list) => list.findIndex((other) => other.id === item.id) === index,
          );
          const next = mergedList.slice(-50);
          saveConflicts(next);
          return next;
        });
      }
      return report;
    },
    [commit, saveNow],
  );

  const dismissConflicts = useCallback((id?: string) => {
    setConflicts((previous) => {
      const next = previous.filter((item) => id !== undefined && item.id !== id);
      saveConflicts(next);
      return next;
    });
  }, []);

  const resetAll = useCallback(() => {
    const empty = emptyData();
    saveNow(empty);
    commit(empty);
    replaceUndoRef.current = null;
  }, [commit, saveNow]);

  const authorFor = useCallback(
    (book: Book): string => {
      const own = book.author.trim();
      if (own) return own;
      const profile = dataRef.current.settings.profile;
      return profile.penName.trim() || profile.fullName.trim() || "Tanpa penulis";
    },
    [],
  );

  const isFromSync = useCallback((snapshot: AppData) => lastSyncDataRef.current === snapshot, []);

  const getData = useCallback(() => dataRef.current, []);

  const value = useMemo<StoreValue>(
    () => ({
      data,
      getData,
      saveStatus,
      createBook,
      importBook,
      appendImportedChapters,
      updateBook,
      setBookCover,
      removeBookCover,
      deleteBook,
      restoreBook,
      restoreBookById,
      purgeBook,
      addVolume,
      renameVolume,
      deleteVolume,
      moveVolume,
      addChapter,
      updateChapterTitle,
      updateChapterBody,
      moveChapter,
      moveChapterToVolume,
      moveChapterToBook,
      duplicateChapter,
      deleteChapter,
      restoreChapter,
      purgeChapter,
      emptyTrash,
      openChapter,
      snapshotIfChanged,
      manualSnapshot,
      restoreSnapshot,
      replaceAll,
      undoReplace,
      updateSettings,
      updateSync,
      updateProfile,
      addPhrase,
      removePhrase,
      importData,
      applySync,
      isFromSync,
      saveSyncBase,
      conflicts,
      dismissConflicts,
      resetAll,
      authorFor,
    }),
    [
      data,
      getData,
      saveStatus,
      createBook,
      importBook,
      appendImportedChapters,
      updateBook,
      setBookCover,
      removeBookCover,
      deleteBook,
      restoreBook,
      restoreBookById,
      purgeBook,
      addVolume,
      renameVolume,
      deleteVolume,
      moveVolume,
      addChapter,
      updateChapterTitle,
      updateChapterBody,
      moveChapter,
      moveChapterToVolume,
      moveChapterToBook,
      duplicateChapter,
      deleteChapter,
      restoreChapter,
      purgeChapter,
      emptyTrash,
      openChapter,
      snapshotIfChanged,
      manualSnapshot,
      restoreSnapshot,
      replaceAll,
      undoReplace,
      updateSettings,
      updateSync,
      updateProfile,
      addPhrase,
      removePhrase,
      importData,
      applySync,
      isFromSync,
      saveSyncBase,
      conflicts,
      dismissConflicts,
      resetAll,
      authorFor,
    ],
  );

  return <StoreContext.Provider value={value}>{children}</StoreContext.Provider>;
}

export function useStore(): StoreValue {
  const value = useContext(StoreContext);
  if (!value) throw new Error("useStore harus dipakai di dalam StoreProvider.");
  return value;
}

export function useBook(id: string | undefined): Book | undefined {
  const { data } = useStore();
  return data.books.find((book) => book.id === id && book.deletedAt === null);
}

export function useChapter(id: string | undefined): Chapter | undefined {
  const { data } = useStore();
  return data.chapters.find((chapter) => chapter.id === id);
}
