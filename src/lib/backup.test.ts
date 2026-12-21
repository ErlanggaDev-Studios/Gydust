import { describe, expect, it } from "vitest";
import {
  exportJson,
  mergeDataWithConflicts,
  mergeReport,
  parseBackup,
} from "./backup";
import { SCHEMA_VERSION, TOMBSTONE_TTL_MILLIS } from "./defaults";
import type { AppData, Book, Chapter, Settings } from "./types";

function book(id = "b1", updatedAt = 10): Book {
  return {
    id,
    title: `Buku ${id}`,
    author: "",
    tags: [],
    cover: 0,
    coverImage: "",
    volumes: [],
    createdAt: 1,
    updatedAt,
  };
}

function chapter(
  id: string,
  body: string,
  updatedAt: number,
  extra: Partial<Chapter> = {},
): Chapter {
  return {
    id,
    bookId: "b1",
    volumeId: null,
    title: `Bab ${id}`,
    body,
    markdown: false,
    spans: [],
    order: 0,
    createdAt: 1,
    updatedAt,
    deletedAt: null,
    ...extra,
  };
}

function settings(portableUpdatedAt = 0): Settings {
  return {
    theme: "kertas",
    fontSize: 19,
    lineHeight: 1.75,
    font: "serif",
    dailyGoal: 500,
    widthDp: 720,
    paragraphSpacing: 0.6,
    rulings: false,
    phrases: ["a"],
    lastDocId: null,
    exportFont: "ask",
    seenExportFontTip: false,
    autoBackup: false,
    backupFolder: "",
    backupDocUri: "",
    lastBackupAt: 0,
    exportFolder: "",
    editorFontKey: "",
    profile: { penName: "", fullName: "", bio: "" },
    sync: {
      enabled: false,
      provider: "off",
      uploadOnClose: true,
      mergeOnOpen: true,
      webdavUrl: "",
      webdavUser: "",
      webdavPassword: "",
      githubRepo: "",
      githubPath: "libratamentum.json",
      githubBranch: "main",
      githubToken: "",
      clientId: "",
      clientSecret: "",
      accessToken: "",
      refreshToken: "",
      tokenExpiresAt: 0,
      lastSyncAt: 0,
      lastError: "",
      portableUpdatedAt,
    },
  };
}

function data(partial: Partial<AppData> = {}): AppData {
  return {
    schema: SCHEMA_VERSION,
    books: [book()],
    chapters: [],
    snapshots: [],
    daily: [],
    tombstones: [],
    settings: settings(),
    ...partial,
  };
}

describe("merge per bab", () => {
  it("memakai updatedAt terbaru dan menggabungkan riwayat", () => {
    const local = data({
      chapters: [chapter("c1", "lokal", 20)],
      snapshots: [{ id: "s1", chapterId: "c1", body: "lama", kind: "auto", createdAt: 1, title: "c1", spans: [] }],
    });
    const remote = data({
      chapters: [chapter("c1", "jauh", 30)],
      snapshots: [{ id: "s2", chapterId: "c1", body: "jauh", kind: "auto", createdAt: 2, title: "c1", spans: [] }],
    });
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.chapters[0].body).toBe("jauh");
    expect(merged.snapshots.map((item) => item.id)).toEqual(expect.arrayContaining(["s1", "s2"]));
    expect(merged.schema).toBe(3);
  });

  it("statistik memakai angka terbesar", () => {
    const local = data({ daily: [{ date: "2026-01-01", words: 100 }] });
    const remote = data({ daily: [{ date: "2026-01-01", words: 80 }, { date: "2026-01-02", words: 20 }] });
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.daily).toEqual([
      { date: "2026-01-01", words: 100 },
      { date: "2026-01-02", words: 20 },
    ]);
  });
});

describe("konflik", () => {
  it("membuat snapshot konflik dan mencatat id-nya", () => {
    const local = data({ chapters: [chapter("c1", "versi lokal", 20)] });
    const remote = data({ chapters: [chapter("c1", "versi remote", 30)] });
    const { data: merged, conflicts } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.chapters[0].body).toBe("versi remote");
    expect(conflicts).toEqual(["konflik-c1-20"]);
    const snapshot = merged.snapshots.find((item) => item.id === "konflik-c1-20");
    expect(snapshot?.kind).toBe("konflik");
    expect(snapshot?.body).toBe("versi lokal");
    expect(snapshot?.createdAt).toBe(30);
  });

  it("perubahan sampah bukan konflik", () => {
    const local = data({ chapters: [chapter("c1", "sama", 20)] });
    const remote = data({ chapters: [chapter("c1", "sama", 20, { deletedAt: 25 })] });
    const { conflicts } = mergeDataWithConflicts(local, remote, 100);
    expect(conflicts).toEqual([]);
  });

  it("laporan menghitung perubahan", () => {
    const local = data({ chapters: [chapter("c1", "a", 10)] });
    const remote = data({
      books: [book("b1"), book("b2", 20)],
      chapters: [chapter("c1", "b", 20), chapter("c2", "x", 20, { bookId: "b2" })],
    });
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    const report = mergeReport(local, merged);
    expect(report.changed).toBe(true);
    expect(report.newBooks).toBe(1);
    expect(report.newChapters).toBe(1);
    expect(report.changedChapters).toBe(1);
  });
});

describe("tombstone", () => {
  it("tombstone bab lebih baru menyembunyikan bab", () => {
    const local = data({ chapters: [chapter("c1", "baru", 40)] });
    const remote = data({ tombstones: [{ id: "c1", kind: "chapter", deletedAt: 50 }] });
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.tombstones).toHaveLength(1);
    expect(merged.chapters).toHaveLength(0);
  });

  it("tombstone lebih lama dari suntingan dibuang", () => {
    const local = data({ chapters: [chapter("c1", "baru", 60)] });
    const remote = data({ tombstones: [{ id: "c1", kind: "chapter", deletedAt: 50 }] });
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.chapters.map((item) => item.id)).toEqual(["c1"]);
  });

  it("tombstone buku menyembunyikan buku dan babnya", () => {
    const local = data({ chapters: [chapter("c1", "x", 10)] });
    const remote = data({ tombstones: [{ id: "b1", kind: "book", deletedAt: 20 }] });
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.books).toHaveLength(0);
    expect(merged.chapters).toHaveLength(0);
  });

  it("tombstone kedaluwarsa setelah 90 hari", () => {
    const now = TOMBSTONE_TTL_MILLIS + 1_000;
    const local = data({ tombstones: [{ id: "c1", kind: "chapter", deletedAt: 10 }] });
    const { data: merged } = mergeDataWithConflicts(local, data(), now);
    expect(merged.tombstones).toHaveLength(0);
  });
});

describe("setelan portabel", () => {
  it("memakai sisi dengan portableUpdatedAt terbaru tanpa menyentuh setelan perangkat", () => {
    const local = settings(10);
    local.theme = "malam";
    local.dailyGoal = 900;
    local.sync.portableUpdatedAt = 100;
    local.profile = { penName: "Lokal", fullName: "", bio: "" };
    const remote = settings(10);
    remote.theme = "kertas";
    remote.dailyGoal = 200;
    remote.phrases = ["b"];
    remote.sync.portableUpdatedAt = 200;
    remote.profile = { penName: "Jauh", fullName: "", bio: "" };
    const { data: merged } = mergeDataWithConflicts(
      data({ settings: local }),
      data({ settings: remote }),
      500,
    );
    expect(merged.settings.theme).toBe("malam");
    expect(merged.settings.dailyGoal).toBe(200);
    expect(merged.settings.phrases).toEqual(["b"]);
    expect(merged.settings.profile.penName).toBe("Jauh");
    expect(merged.settings.sync.portableUpdatedAt).toBe(200);
  });
});

describe("ekspor", () => {
  it("tidak memuat token, rahasia, client ID, atau penanda terakhir", () => {
    const local = data();
    local.settings.lastDocId = "c1";
    local.settings.sync.webdavPassword = "sandi";
    local.settings.sync.githubToken = "ghp_x";
    local.settings.sync.clientId = "client-123";
    local.settings.sync.clientSecret = "rahasia";
    local.settings.sync.accessToken = "akses";
    local.settings.sync.refreshToken = "segar";
    local.settings.sync.tokenExpiresAt = 123;
    const parsed = JSON.parse(exportJson(local)) as AppData;
    expect(parsed.schema).toBe(3);
    expect(parsed.settings.lastDocId).toBeNull();
    expect(parsed.settings.sync.webdavPassword).toBe("");
    expect(parsed.settings.sync.githubToken).toBe("");
    expect(parsed.settings.sync.clientId).toBe("");
    expect(parsed.settings.sync.clientSecret).toBe("");
    expect(parsed.settings.sync.accessToken).toBe("");
    expect(parsed.settings.sync.refreshToken).toBe("");
    expect(parsed.settings.sync.tokenExpiresAt).toBe(0);
  });

  it("parseBackup menolak skema yang lebih baru", () => {
    expect(() => parseBackup(JSON.stringify({ schema: 4, chapters: [] }))).toThrow(/lebih baru/);
  });
});
