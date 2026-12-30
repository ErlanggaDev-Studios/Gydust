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
    deletedAt: null,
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

describe("aturan gabung bab dan buku", () => {
  it("buku dan bab yang hanya ada di satu sisi selalu digabung", () => {
    const local = data({ books: [book("b1")], chapters: [chapter("c1", "novel A", 10)] });
    const remote = data({
      books: [book("b2")],
      chapters: [chapter("c2", "novel B", 10, { bookId: "b2" })],
    });
    const { data: merged, conflicts } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.books.map((item) => item.id).sort()).toEqual(["b1", "b2"]);
    expect(merged.chapters.map((item) => item.id).sort()).toEqual(["c1", "c2"]);
    expect(conflicts).toEqual([]);
  });

  it("bab kosong kalah dari bab terisi tanpa konflik walau lebih baru", () => {
    const local = data({ chapters: [chapter("c1", "   ", 30)] });
    const remote = data({ chapters: [chapter("c1", "isi bab", 10)] });
    const { data: merged, conflicts } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.chapters[0].body).toBe("isi bab");
    expect(conflicts).toEqual([]);
  });

  it("bab kosong di remote tidak mengalahkan bab terisi di lokal", () => {
    const local = data({ chapters: [chapter("c1", "isi bab", 10)] });
    const remote = data({ chapters: [chapter("c1", "", 30)] });
    const { data: merged, conflicts } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.chapters[0].body).toBe("isi bab");
    expect(conflicts).toEqual([]);
  });

  it("satu sisi tidak berubah sejak sync terakhir: versi yang berubah menang tanpa konflik", () => {
    const base = data({ chapters: [chapter("c1", "awal", 10)] });
    const local = data({ chapters: [chapter("c1", "awal", 10)] });
    const remote = data({ chapters: [chapter("c1", "diubah remote", 20)] });
    const { data: merged, conflicts } = mergeDataWithConflicts(local, remote, 100, base);
    expect(merged.chapters[0].body).toBe("diubah remote");
    expect(conflicts).toEqual([]);
  });

  it("sisi lokal yang berubah menang bila remote tidak berubah", () => {
    const base = data({ chapters: [chapter("c1", "awal", 10)] });
    const local = data({ chapters: [chapter("c1", "diubah lokal", 20)] });
    const remote = data({ chapters: [chapter("c1", "awal", 10)] });
    const { data: merged, conflicts } = mergeDataWithConflicts(local, remote, 100, base);
    expect(merged.chapters[0].body).toBe("diubah lokal");
    expect(conflicts).toEqual([]);
  });

  it("kedua sisi berubah: waktu terbaru menang, versi kalah jadi riwayat konflik", () => {
    const base = data({ chapters: [chapter("c1", "awal", 10)] });
    const local = data({ chapters: [chapter("c1", "ubah lokal", 20)] });
    const remote = data({ chapters: [chapter("c1", "ubah remote", 30)] });
    const { data: merged, conflicts } = mergeDataWithConflicts(local, remote, 100, base);
    expect(merged.chapters[0].body).toBe("ubah remote");
    expect(conflicts).toEqual(["konflik-c1-20"]);
    expect(merged.snapshots.find((item) => item.id === "konflik-c1-20")?.body).toBe("ubah lokal");
  });

  it("selisih di bawah 1 menit: jumlah kata lebih banyak menentukan", () => {
    const local = data({ chapters: [chapter("c1", "pendek", 30_000)] });
    const remote = data({ chapters: [chapter("c1", "lebih panjang teksnya", 10_000)] });
    const { data: merged, conflicts } = mergeDataWithConflicts(local, remote, 100_000);
    expect(merged.chapters[0].body).toBe("lebih panjang teksnya");
    expect(conflicts).toEqual(["konflik-c1-30000"]);
    expect(merged.snapshots.find((item) => item.id === "konflik-c1-30000")?.body).toBe("pendek");
  });

  it("selisih lebih dari 1 menit: waktu terbaru menang walau teksnya lebih pendek", () => {
    const local = data({ chapters: [chapter("c1", "pendek", 100_000)] });
    const remote = data({ chapters: [chapter("c1", "lebih panjang teksnya", 10_000)] });
    const { data: merged } = mergeDataWithConflicts(local, remote, 200_000);
    expect(merged.chapters[0].body).toBe("pendek");
  });

  it("waktu sama persis: jumlah kata menentukan, lalu lokal bila sama", () => {
    const local = data({ chapters: [chapter("c1", "dua kata", 20)] });
    const remote = data({ chapters: [chapter("c1", "tiga kata lagi", 20)] });
    expect(mergeDataWithConflicts(local, remote, 100).data.chapters[0].body).toBe("tiga kata lagi");
    const same = data({ chapters: [chapter("c1", "teks lokal", 20)] });
    const other = data({ chapters: [chapter("c1", "teks jauh", 20)] });
    expect(mergeDataWithConflicts(same, other, 100).data.chapters[0].body).toBe("teks lokal");
  });

  it("metadata buku memakai versi yang terakhir diubah", () => {
    const local = data({
      books: [{ ...book("b1", 10), title: "Judul lama", cover: 0, author: "Lama" }],
    });
    const remote = data({
      books: [{ ...book("b1", 30), title: "Judul baru", cover: 2, author: "Baru" }],
    });
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.books[0].title).toBe("Judul baru");
    expect(merged.books[0].cover).toBe(2);
    expect(merged.books[0].author).toBe("Baru");
  });
});

describe("hapus buku dan bab strict newest", () => {
  it("hapus buku lebih baru dari suntingan menang dan tetap ada di Sampah", () => {
    const local = data({ books: [{ ...book("b1", 10), title: "Judul lama" }] });
    const remote = data({ books: [{ ...book("b1", 40), title: "Judul saat hapus" }] });
    remote.books[0].deletedAt = 50;
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.books).toHaveLength(1);
    expect(merged.books[0].title).toBe("Judul saat hapus");
    expect(merged.books[0].deletedAt).toBe(50);
  });

  it("suntingan buku lebih baru dari hapus menang dan tidak jadi dihapus", () => {
    const local = data({ books: [book("b1", 60)] });
    local.books[0].title = "Judul baru";
    const remote = data({ books: [book("b1", 10)] });
    remote.books[0].deletedAt = 50;
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.books[0].title).toBe("Judul baru");
    expect(merged.books[0].deletedAt).toBeNull();
  });

  it("hapus bab lebih baru dari suntingan menang dan tetap bisa dipulihkan", () => {
    const local = data({ chapters: [chapter("c1", "versi baru", 60)] });
    const remote = data({ chapters: [chapter("c1", "versi lama", 10, { deletedAt: 80 })] });
    const { data: merged, conflicts } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.chapters[0].body).toBe("versi lama");
    expect(merged.chapters[0].deletedAt).toBe(80);
    expect(conflicts).toEqual([]);
  });

  it("suntingan bab lebih baru dari hapus menang dan tidak jadi dihapus", () => {
    const local = data({ chapters: [chapter("c1", "versi baru", 60)] });
    const remote = data({ chapters: [chapter("c1", "versi lama", 10, { deletedAt: 50 })] });
    const { data: merged, conflicts } = mergeDataWithConflicts(remote, local, 100);
    expect(merged.chapters[0].body).toBe("versi baru");
    expect(merged.chapters[0].deletedAt).toBeNull();
    expect(conflicts).toEqual([]);
  });

  it("hapus di satu sisi saat sisi lain tidak punya data masuk Sampah", () => {
    const local = data({ books: [book("b1", 10)], chapters: [chapter("c1", "isi", 10)] });
    const remote = data();
    local.books[0].deletedAt = 50;
    local.chapters[0].deletedAt = 50;
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.books[0].deletedAt).toBe(50);
    expect(merged.chapters[0].deletedAt).toBe(50);
  });

  it("pemulihan dari Sampah mengalahkan hapus lama dan tombstone", () => {
    const local = data({
      books: [book("b1", 90)],
      chapters: [chapter("c1", "isi", 90)],
    });
    const remote = data({
      books: [{ ...book("b1", 10), deletedAt: 50 }],
      chapters: [chapter("c1", "isi", 10, { deletedAt: 50 })],
      tombstones: [{ id: "b1", kind: "book", deletedAt: 60 }],
    });
    const { data: merged } = mergeDataWithConflicts(local, remote, 100);
    expect(merged.books).toHaveLength(1);
    expect(merged.books[0].deletedAt).toBeNull();
    expect(merged.chapters[0].deletedAt).toBeNull();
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

  it("parseBackup menghapus token Dropbox lama saat migrasi ke penyedia lain tapi mempertahankannya bila Dropbox aktif", () => {
    const legacy = (provider: string) => {
      const value = data();
      value.settings.sync.provider = provider as typeof value.settings.sync.provider;
      value.settings.sync.accessToken = "akses";
      value.settings.sync.refreshToken = "segar";
      value.settings.sync.tokenExpiresAt = 123;
      return JSON.stringify(value);
    };
    const migrated = parseBackup(legacy("drive"));
    expect(migrated.books).toHaveLength(1);
    expect(migrated.settings.sync.accessToken).toBe("");
    expect(migrated.settings.sync.refreshToken).toBe("");
    expect(migrated.settings.sync.tokenExpiresAt).toBe(0);
    const active = parseBackup(legacy("dropbox"));
    expect(active.settings.sync.accessToken).toBe("akses");
    expect(active.settings.sync.refreshToken).toBe("segar");
    expect(active.settings.sync.tokenExpiresAt).toBe(123);
  });

  it("parseBackup menolak skema yang lebih baru", () => {
    expect(() => parseBackup(JSON.stringify({ schema: 4, chapters: [] }))).toThrow(/lebih baru/);
  });
});

describe("mergeReport: perubahan selain bab dan buku", () => {
  const base = () => parseBackup(JSON.stringify({ schema: 1, books: [], chapters: [] }));

  it("menandai setelan, statistik, dan tombstone dari cloud sebagai perubahan", () => {
    const local = base();
    const settings = {
      ...local.settings,
      dailyGoal: local.settings.dailyGoal + 100,
      sync: { ...local.settings.sync, portableUpdatedAt: 5 },
    };
    expect(mergeReport(local, { ...local, settings }).changed).toBe(true);
    expect(mergeReport(local, { ...local, daily: [{ date: "2026-01-01", words: 5 }] }).changed).toBe(true);
    const tombstones = [{ kind: "book" as const, id: "x", deletedAt: Date.now() }];
    expect(mergeReport(local, { ...local, tombstones }).changed).toBe(true);
    expect(mergeReport(local, base()).changed).toBe(false);
  });
});
