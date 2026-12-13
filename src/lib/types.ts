export type ThemeId = "paper" | "sepia" | "night" | "graphite";
export type FontId = "serif" | "sans" | "mono";
export type SnapshotReason = "auto" | "manual" | "before-restore";

export interface Book {
  id: string;
  title: string;
  author: string;
  color: string;
  /** Gambar sampul sebagai data URL; kosong berarti sampul warna. */
  coverImage?: string;
  /** Gambar asli sebelum dipotong, supaya potongan bisa diatur ulang. */
  coverSource?: string;
  tags: string[];
  createdAt: number;
  updatedAt: number;
}

export interface Volume {
  id: string;
  bookId: string;
  title: string;
  order: number;
  createdAt: number;
}

export interface Doc {
  id: string;
  bookId: string;
  volumeId: string | null;
  title: string;
  body: string;
  markdown: boolean;
  order: number;
  createdAt: number;
  updatedAt: number;
  deletedAt: number | null;
}

export interface Snapshot {
  id: string;
  docId: string;
  title: string;
  body: string;
  markdown: boolean;
  reason: SnapshotReason;
  createdAt: number;
}

export interface AuthorProfile {
  /** Nama yang tercetak di sampul dan berkas ekspor. */
  penName: string;
  /** Nama asli untuk catatan pemilik profil. */
  fullName: string;
  bio: string;
}

export interface Settings {
  theme: ThemeId;
  font: FontId;
  /** Nama keluarga font dari paket unduhan. Kosong berarti font bawaan. */
  customFont: string;
  fontSize: number;
  lineHeight: number;
  paragraphSpacing: number;
  pageWidth: number;
  typewriter: boolean;
  rulings: boolean;
  dailyGoal: number;
  phrases: string[];
  lastDocId: string | null;
  profile: AuthorProfile;
}

export interface AppData {
  schema: number;
  books: Book[];
  volumes: Volume[];
  docs: Doc[];
  snapshots: Snapshot[];
  stats: Record<string, number>;
  settings: Settings;
}
