/**
 * Cadangan Android memakai `chapters` dan volume di dalam buku.
 * Cadangan web memakai `docs` dan daftar `volumes` terpisah.
 * Fungsi ini membaca cadangan Android dan mengubahnya ke bentuk web.
 */

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function text(value: unknown, fallback = ""): string {
  return typeof value === "string" ? value : fallback;
}

function number(value: unknown, fallback = 0): number {
  return typeof value === "number" && Number.isFinite(value) ? value : fallback;
}

function list(value: unknown): unknown[] {
  return Array.isArray(value) ? value : [];
}

const THEMES: Record<string, string> = {
  kertas: "paper",
  sepia: "sepia",
  malam: "night",
  grafit: "graphite",
};

const REASONS: Record<string, string> = {
  auto: "auto",
  manual: "manual",
  "sebelum-pulih": "before-restore",
};

export function isAndroidBackup(input: unknown): boolean {
  return isRecord(input) && Array.isArray(input.chapters) && !Array.isArray(input.docs);
}

export function androidBackupToWeb(input: Record<string, unknown>): Record<string, unknown> | null {
  const rawBooks = list(input.books).filter(isRecord);
  if (rawBooks.length === 0) return null;

  const volumes: Array<Record<string, unknown>> = [];
  const books = rawBooks.flatMap((book) => {
    const id = text(book.id);
    if (!id) return [];
    list(book.volumes).filter(isRecord).forEach((volume, index) => {
      const volumeId = text(volume.id);
      if (!volumeId) return;
      volumes.push({
        id: volumeId,
        bookId: id,
        title: text(volume.title, "Bagian baru"),
        order: index,
        createdAt: number(book.createdAt),
      });
    });
    return [
      {
        id,
        title: text(book.title, "Tanpa judul"),
        author: text(book.author),
        color: text(book.color, "clay"),
        tags: list(book.tags).filter((tag): tag is string => typeof tag === "string"),
        createdAt: number(book.createdAt, Date.now()),
        updatedAt: number(book.updatedAt, Date.now()),
      },
    ];
  });

  const bookIds = new Set(books.map((book) => book.id));
  const volumeIds = new Set(volumes.map((volume) => volume.id));

  const docs = list(input.chapters)
    .filter(isRecord)
    .flatMap((chapter) => {
      const id = text(chapter.id);
      const bookId = text(chapter.bookId);
      if (!id || !bookIds.has(bookId)) return [];
      const volumeId = text(chapter.volumeId);
      return [
        {
          id,
          bookId,
          volumeId: volumeId && volumeIds.has(volumeId) ? volumeId : null,
          title: text(chapter.title, "Tanpa judul"),
          body: text(chapter.body),
          // Gaya Android disimpan sebagai rentang. Web belum punya rentang gaya,
          // jadi teksnya dibaca apa adanya tanpa penanda.
          markdown: false,
          order: number(chapter.order),
          createdAt: number(chapter.createdAt, Date.now()),
          updatedAt: number(chapter.updatedAt, Date.now()),
          deletedAt: number(chapter.deletedAt) || null,
        },
      ];
    });

  const docIds = new Set(docs.map((doc) => doc.id));

  const snapshots = list(input.snapshots)
    .filter(isRecord)
    .flatMap((snapshot) => {
      const docId = text(snapshot.chapterId);
      if (!docIds.has(docId)) return [];
      return [
        {
          id: text(snapshot.id) || `${docId}-${number(snapshot.createdAt)}`,
          docId,
          title: text(snapshot.title),
          body: text(snapshot.body),
          markdown: false,
          reason: REASONS[text(snapshot.kind)] ?? "auto",
          createdAt: number(snapshot.createdAt, Date.now()),
        },
      ];
    });

  const stats: Record<string, number> = {};
  list(input.daily).filter(isRecord).forEach((entry) => {
    const date = text(entry.date);
    const words = number(entry.words);
    if (/^\d{4}-\d{2}-\d{2}$/.test(date) && words > 0) stats[date] = words;
  });

  const rawSettings = isRecord(input.settings) ? input.settings : {};
  const settings = {
    theme: THEMES[text(rawSettings.theme)] ?? "paper",
    font: ["serif", "sans", "mono"].includes(text(rawSettings.font))
      ? text(rawSettings.font)
      : "serif",
    fontSize: number(rawSettings.fontSize, 19),
    lineHeight: number(rawSettings.lineHeight, 1.75),
    paragraphSpacing: Math.round(number(rawSettings.paragraphSpacing, 0.6) * 24),
    pageWidth: number(rawSettings.widthDp, 720),
    typewriter: false,
    rulings: rawSettings.rulings === true,
    dailyGoal: number(rawSettings.dailyGoal, 500),
    phrases: list(rawSettings.phrases).filter((item): item is string => typeof item === "string"),
    lastDocId: null,
    // Profil penulis ikut dipindahkan supaya nama penulis tidak hilang.
    profile: isRecord(rawSettings.profile)
      ? {
          penName: text(rawSettings.profile.penName),
          fullName: text(rawSettings.profile.fullName),
          bio: text(rawSettings.profile.bio),
        }
      : { penName: "", fullName: "", bio: "" },
  };

  return { schema: 1, books, volumes, docs, snapshots, stats, settings };
}
