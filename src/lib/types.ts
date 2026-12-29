/** Model data web, sama dengan Android 1.4.1 (skema 2). */

export type ThemeId = "kertas" | "sepia" | "malam" | "grafit";
export type FontId = "serif" | "sans" | "mono";
export type RichStyle = "BOLD" | "ITALIC" | "CODE" | "HEADING" | "BULLET" | "QUOTE";
export type SnapshotKind = "auto" | "manual" | "sebelum-pulih" | "sebelum-ganti" | "konflik";
export type SyncProviderKey = "off" | "webdav" | "drive" | "dropbox" | "github" | "lan";

export interface StyleSpan {
  start: number;
  end: number;
  style: RichStyle;
}

export interface Volume {
  id: string;
  title: string;
}

export interface Book {
  id: string;
  title: string;
  /** Nama penulis di sampul dan ekspor. Kosong berarti ikut nama pena di profil. */
  author: string;
  tags: string[];
  /** Indeks gradien sampul 0..4. */
  cover: number;
  /** Data URL gambar sampul; kosong berarti sampul warna. */
  coverImage: string;
  /** Gambar asli sebelum dipotong, untuk mengatur ulang potongan. */
  coverSource?: string;
  volumes: Volume[];
  createdAt: number;
  updatedAt: number;
  /** Waktu buku dipindahkan ke Sampah; null berarti buku aktif. */
  deletedAt: number | null;
}

export interface Chapter {
  id: string;
  bookId: string;
  volumeId: string | null;
  title: string;
  body: string;
  /** Tidak dipakai lagi; dipertahankan agar cadangan lama tetap terbaca. */
  markdown: boolean;
  spans: StyleSpan[];
  order: number;
  createdAt: number;
  updatedAt: number;
  deletedAt: number | null;
}

export interface Snapshot {
  id: string;
  chapterId: string;
  body: string;
  kind: SnapshotKind;
  createdAt: number;
  title: string;
  spans: StyleSpan[];
}

/** Penanda hapus permanen untuk buku, bab, atau bagian, disimpan 90 hari di cloud. */
export interface Tombstone {
  id: string;
  /** "book", "chapter", atau "volume". */
  kind: "book" | "chapter" | "volume";
  deletedAt: number;
}

export interface DayStat {
  date: string;
  words: number;
}

export interface AuthorProfile {
  penName: string;
  fullName: string;
  bio: string;
}

export interface SyncSettings {
  enabled: boolean;
  provider: SyncProviderKey;
  uploadOnClose: boolean;
  mergeOnOpen: boolean;
  webdavUrl: string;
  webdavUser: string;
  webdavPassword: string;
  githubRepo: string;
  githubPath: string;
  githubBranch: string;
  githubToken: string;
  clientId: string;
  clientSecret: string;
  accessToken: string;
  refreshToken: string;
  tokenExpiresAt: number;
  lastSyncAt: number;
  lastError: string;
  /** Waktu perubahan setelan portabel terakhir, untuk merge cloud. */
  portableUpdatedAt: number;
}

export interface Settings {
  theme: ThemeId;
  fontSize: number;
  lineHeight: number;
  font: FontId;
  dailyGoal: number;
  widthDp: number;
  /** Jarak antarparagraf pratinjau, 0..1.5 (dikali 22px). */
  paragraphSpacing: number;
  rulings: boolean;
  phrases: string[];
  lastDocId: string | null;
  /** "ask" berarti tanya huruf setiap kali ekspor. */
  exportFont: string;
  seenExportFontTip: boolean;
  autoBackup: boolean;
  backupFolder: string;
  backupDocUri: string;
  lastBackupAt: number;
  exportFolder: string;
  /** Kunci font terpasang untuk editor. Kosong berarti ikut font. */
  editorFontKey: string;
  profile: AuthorProfile;
  sync: SyncSettings;
}

export interface AppData {
  schema: number;
  books: Book[];
  chapters: Chapter[];
  snapshots: Snapshot[];
  daily: DayStat[];
  tombstones: Tombstone[];
  settings: Settings;
}
