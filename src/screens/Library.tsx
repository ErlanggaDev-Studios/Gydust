import { useEffect, useMemo, useRef, useState } from "react";
import {
  BarChart3,
  Clock3,
  CloudUpload,
  FileUp,
  LibraryBig,
  MoreVertical,
  Plus,
  Search,
  Settings as SettingsIcon,
  X,
} from "lucide-react";
import { BookCover } from "../components/Cover";
import { CoverCropDialog } from "../components/CoverCropDialog";
import { BookDialog, readFileAsDataUrl } from "../components/BookDialog";
import { EmptyState } from "../components/EmptyState";
import { ExportSheet } from "../components/ExportSheet";
import { ImportSheet } from "../components/ImportSheet";
import { ConfirmDialog } from "../components/Modal";
import { Menu, MenuItem, MenuLabel, MenuSeparator } from "../components/Menu";
import { IconAction, TopBar } from "../components/TopBar";
import { documentForBook } from "../lib/export";
import type { ExportDocument } from "../lib/canvas";
import { exportJson } from "../lib/backup";
import { getFolder, writeToFolder } from "../lib/folders";
import {
  EASE_OUT,
  EASE_SOFT,
  EASE_STANDARD,
  SPRING_EASE,
  entranceStyle,
  useDisplayMode,
  useEntranceGate,
  useReducedMotion,
} from "../lib/motion";
import { navigate } from "../lib/router";
import { useStore, type BookUndo } from "../lib/store";
import {
  countWords,
  downloadFile,
  formatDate,
  formatNumber,
  relative,
} from "../lib/text";
import { showSnackbar, toast } from "../lib/toast";
import { isGoogleConnected } from "../lib/syncEngine";

const BACKUP_DAYS = 5;
const BACKUP_CARD_DISMISSED_KEY = "libratamentum.backupCardDismissed";

export function LibraryScreen() {
  const { data, deleteBook, restoreBook, setBookCover, removeBookCover, updateSettings } = useStore();
  const mode = useDisplayMode();
  const reduced = useReducedMotion();
  const play = useEntranceGate(
    { key: "library", maxIndex: 5, duration: 320, stagger: 16, tail: 60 },
    reduced,
  );
  const [dialog, setDialog] = useState<{ open: boolean; bookId?: string }>({ open: false });
  const [deleteTarget, setDeleteTarget] = useState<string | null>(null);
  const [exportDoc, setExportDoc] = useState<ExportDocument | null>(null);
  const [importOpen, setImportOpen] = useState(false);
  const [crop, setCrop] = useState<{ bookId: string; source: string } | null>(null);
  const [backupBusy, setBackupBusy] = useState(false);
  const [backupDismissed, setBackupDismissed] = useState(() => {
    try {
      return localStorage.getItem(BACKUP_CARD_DISMISSED_KEY) === "1";
    } catch {
      return false;
    }
  });
  const [driveConnected, setDriveConnected] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const pendingBookRef = useRef<string | null>(null);

  const activeBooks = useMemo(
    () => data.books.filter((book) => book.deletedAt === null),
    [data.books],
  );
  const activeBookIds = useMemo(() => new Set(activeBooks.map((book) => book.id)), [activeBooks]);
  const activeChapters = useMemo(
    () => data.chapters.filter((chapter) => chapter.deletedAt === null && activeBookIds.has(chapter.bookId)),
    [data.chapters, activeBookIds],
  );
  const wordsByBook = useMemo(() => {
    const map = new Map<string, { chapters: number; words: number }>();
    for (const chapter of activeChapters) {
      const entry = map.get(chapter.bookId) ?? { chapters: 0, words: 0 };
      entry.chapters += 1;
      entry.words += countWords(chapter.body);
      map.set(chapter.bookId, entry);
    }
    return map;
  }, [activeChapters]);

  const resume = data.settings.lastDocId
    ? activeChapters.find((chapter) => chapter.id === data.settings.lastDocId)
    : undefined;
  const resumeBook = resume ? activeBooks.find((book) => book.id === resume.bookId) : undefined;

  const sync = data.settings.sync;
  useEffect(() => {
    let alive = true;
    if (!sync.enabled || sync.provider !== "drive") {
      setDriveConnected(false);
      return () => {
        alive = false;
      };
    }
    void isGoogleConnected()
      .then((value) => {
        if (alive) setDriveConnected(value);
      })
      .catch(() => {
        if (alive) setDriveConnected(false);
      });
    return () => {
      alive = false;
    };
  }, [sync.enabled, sync.provider, sync.lastSyncAt]);

  const lastBackupAt = data.settings.lastBackupAt;
  const showBackupReminder =
    activeBooks.length > 0 &&
    activeChapters.length > 0 &&
    !backupDismissed &&
    !driveConnected &&
    (lastBackupAt === 0 || Date.now() - lastBackupAt >= BACKUP_DAYS * 86_400_000);

  const dismissBackupReminder = () => {
    setBackupDismissed(true);
    try {
      localStorage.setItem(BACKUP_CARD_DISMISSED_KEY, "1");
    } catch {
      // Penyimpanan diblokir: kartu tetap tertutup selama tab ini terbuka.
    }
  };

  const backupNow = async () => {
    if (backupBusy) return;
    setBackupBusy(true);
    try {
      const json = exportJson(data);
      const filename = `libratamentum-cadangan-${new Date().toISOString().slice(0, 10)}.json`;
      const handle = await getFolder("backup");
      let savedToFolder = false;
      if (handle) {
        const written = await writeToFolder("backup", filename, json, handle);
        savedToFolder = written !== null;
      }
      if (!savedToFolder) downloadFile(filename, json, "application/json");
      updateSettings({ lastBackupAt: Date.now() });
      toast(savedToFolder ? `Cadangan tersimpan di folder ${data.settings.backupFolder}.` : "Cadangan JSON tersimpan.", "success");
    } catch {
      toast("Gagal menyimpan cadangan.", "danger");
    } finally {
      setBackupBusy(false);
    }
  };

  const deleteBookNow = (bookId: string) => {
    const book = activeBooks.find((item) => item.id === bookId);
    const undo: BookUndo | null = deleteBook(bookId);
    if (!undo || !book) return;
    showSnackbar({
      message: `Buku “${book.title}” dipindahkan ke Sampah.`,
      actionLabel: "Urungkan",
      onAction: () => {
        restoreBook(undo);
        toast("Buku dikembalikan.");
      },
    });
  };

  const openBookDialog = (bookId?: string) => setDialog({ open: true, bookId });
  const closeDialog = () => setDialog({ open: false, bookId: undefined });

  const targetBook = dialog.bookId ? activeBooks.find((book) => book.id === dialog.bookId) : undefined;
  const deleteBookTarget = deleteTarget ? activeBooks.find((book) => book.id === deleteTarget) : undefined;

  const startCoverPick = (bookId: string) => {
    pendingBookRef.current = bookId;
    fileInputRef.current?.click();
  };

  return (
    <div className="page page--wide">
      <TopBar
        title={mode === "desktop" ? "Pustaka" : "Gydust"}
        subtitle={mode === "desktop" ? `${activeBooks.length} buku · ${formatNumber(activeChapters.length)} naskah` : "Pustaka"}
        actions={
          <>
            <IconAction label="Impor buku" onClick={() => setImportOpen(true)}>
              <FileUp size={19} />
            </IconAction>
            <IconAction label="Cari & ganti" onClick={() => navigate("cari")}>
              <Search size={19} />
            </IconAction>
            <IconAction label="Statistik" onClick={() => navigate("statistik")}>
              <BarChart3 size={19} />
            </IconAction>
            <IconAction label="Setelan" onClick={() => navigate("pengaturan")}>
              <SettingsIcon size={19} />
            </IconAction>
            <IconAction label="Buku baru" onClick={() => openBookDialog()}>
              <Plus size={21} />
            </IconAction>
          </>
        }
      />

      <div className="page-body stack">
        {showBackupReminder ? (
          <section
            className="card card--pad backup-card enter"
            style={entranceStyle(play, {
              index: 0,
              from: "TOP",
              distance: 14,
              duration: 320,
              easing: SPRING_EASE,
              maxIndex: 5,
              stagger: 16,
            })}
          >
            <button
              type="button"
              className="backup-card-close"
              aria-label="Tutup pengingat cadangan"
              onClick={dismissBackupReminder}
            >
              <X size={16} />
            </button>
            <div className="backup-card-icon">
              <CloudUpload size={20} />
            </div>
            <div className="backup-card-text">
              <h2 className="card-title">Cadangkan tulisanmu</h2>
              <p className="card-text">
                Cadangan ada di perangkat ini saja. Unduh berkas JSON supaya tulisanmu aman.
              </p>
            </div>
            <button type="button" className="btn btn-primary btn-sm" onClick={() => void backupNow()} disabled={backupBusy}>
              Cadangkan sekarang
            </button>
          </section>
        ) : null}

        {resume && resumeBook ? (
          <button
            type="button"
            className="card card--pad resume-card enter"
            onClick={() => navigate(`tulis/${resume.id}`)}
            style={entranceStyle(play, {
              index: 1,
              from: "TOP",
              distance: 14,
              duration: 320,
              easing: SPRING_EASE,
              maxIndex: 5,
              stagger: 16,
            })}
          >
            <span className="resume-label">
              <Clock3 size={14} />
              LANJUTKAN
            </span>
            <span className="resume-title">{resume.title}</span>
            <span className="resume-meta">
              {resumeBook.title} · {relative(resume.updatedAt)}
            </span>
          </button>
        ) : null}

        <div
          className="shelf-head enter"
          style={entranceStyle(play, {
            index: 2,
            from: "START",
            distance: 8,
            duration: 220,
            easing: EASE_STANDARD,
            maxIndex: 5,
            stagger: 16,
          })}
        >
          <h2 className="section-heading">Rak buku</h2>
          <span className="shelf-count">{activeBooks.length} buku</span>
        </div>

        {activeBooks.length === 0 ? (
          <div
            className="enter"
            style={entranceStyle(play, {
              index: 3,
              from: "TOP",
              distance: 14,
              duration: 320,
              easing: SPRING_EASE,
              maxIndex: 5,
              stagger: 16,
            })}
          >
            <EmptyState
              icon={<LibraryBig size={26} />}
              title="Rakmu masih kosong"
              text="Mulai satu buku. Tidak perlu judul yang sempurna — judul bisa diubah kapan saja."
              action={
                <button type="button" className="btn btn-primary" onClick={() => openBookDialog()}>
                  <Plus size={17} />
                  Buat buku pertama
                </button>
              }
            />
          </div>
        ) : (
          <div className="book-grid">
            {activeBooks.map((book, index) => {
              const stats = wordsByBook.get(book.id) ?? { chapters: 0, words: 0 };
              const title = (book.title ?? "").trim() || "Tanpa judul";
              const author = (book.author ?? "").trim() || (data.settings.profile?.penName ?? "").trim();
              const tags = book.tags ?? [];
              const hasCover = Boolean(book.coverImage);
              const hasCoverSource = Boolean(book.coverSource || book.coverImage);
              return (
                <article
                  key={book.id}
                  className="card book-row enter"
                  style={entranceStyle(play, {
                    index: Math.min(index + 3, 5),
                    from: "TOP",
                    distance: 14,
                    duration: 320,
                    easing: SPRING_EASE,
                    maxIndex: 5,
                    stagger: 16,
                  })}
                >
                  <button type="button" className="book-row-main" onClick={() => navigate(`buku/${book.id}`)}>
                    <BookCover title={title} cover={book.cover} coverImage={book.coverImage} size="md" />
                    <span className="book-info">
                      <span className="book-title">{title}</span>
                      {author ? <span className="book-author">{author}</span> : null}
                      {tags.length > 0 ? (
                        <span className="book-tags">
                          {tags.slice(0, 3).map((tag) => (
                            <span key={tag} className="tag">
                              {tag}
                            </span>
                          ))}
                          {tags.length > 3 ? <span className="tag tag--more">+{tags.length - 3}</span> : null}
                        </span>
                      ) : null}
                      <span className="book-meta">
                        {stats.chapters} bab · {formatNumber(stats.words)} kata
                      </span>
                      <span className="book-date">Tersunting {relative(book.updatedAt)}</span>
                    </span>
                  </button>
                  <div className="book-row-menu" onClick={(event) => event.stopPropagation()}>
                    <Menu label={`Menu buku ${book.title}`} trigger={<MoreVertical size={18} />}>
                      {(close) => (
                        <>
                          <MenuLabel>{book.title}</MenuLabel>
                          <MenuItem
                            icon={<SettingsIcon size={15} />}
                            onClick={() => {
                              close();
                              openBookDialog(book.id);
                            }}
                          >
                            Ubah buku
                          </MenuItem>
                          <MenuSeparator />
                          <MenuItem
                            onClick={() => {
                              close();
                              startCoverPick(book.id);
                            }}
                          >
                            {hasCover ? "Ganti gambar sampul" : "Pasang gambar sampul"}
                          </MenuItem>
                          {hasCoverSource ? (
                            <MenuItem
                              onClick={() => {
                                close();
                                setCrop({ bookId: book.id, source: book.coverSource || book.coverImage });
                              }}
                            >
                              Atur potongan sampul…
                            </MenuItem>
                          ) : null}
                          {hasCover ? (
                            <MenuItem
                              onClick={() => {
                                close();
                                removeBookCover(book.id);
                                toast("Gambar sampul dihapus.");
                              }}
                            >
                              Hapus gambar sampul
                            </MenuItem>
                          ) : null}
                          <MenuSeparator />
                          <MenuItem
                            onClick={() => {
                              close();
                              setExportDoc(documentForBook(data, book));
                            }}
                          >
                            Ekspor buku…
                          </MenuItem>
                          <MenuItem
                            danger
                            onClick={() => {
                              close();
                              setDeleteTarget(book.id);
                            }}
                          >
                            Hapus buku
                          </MenuItem>
                        </>
                      )}
                    </Menu>
                  </div>
                </article>
              );
            })}
          </div>
        )}

        <footer
          className="list-footer enter"
          style={entranceStyle(play, {
            index: 4,
            from: "BOTTOM",
            distance: 10,
            duration: 220,
            easing: EASE_SOFT,
            maxIndex: 5,
            stagger: 16,
          })}
        >
          <p className="footer-title">Semua terbuka</p>
          <p className="footer-text">Tidak ada akun, iklan, atau versi Pro. Datamu tinggal di perangkat ini.</p>
        </footer>
      </div>

      <BookDialog
        open={dialog.open}
        book={targetBook}
        onClose={closeDialog}
        onSaved={(id) => {
          if (!targetBook) navigate(`buku/${id}`);
          else toast("Buku diperbarui.");
        }}
      />

      <ConfirmDialog
        open={deleteTarget !== null}
        title={deleteBookTarget ? `Hapus “${deleteBookTarget.title}”?` : "Hapus buku?"}
        message="Buku beserta bab dan riwayatnya akan dipindahkan ke Sampah. Kamu bisa memulihkannya nanti."
        confirmLabel="Hapus buku"
        onClose={() => setDeleteTarget(null)}
        onConfirm={() => {
          if (deleteTarget) deleteBookNow(deleteTarget);
        }}
      />

      <ExportSheet open={exportDoc !== null} doc={exportDoc} onClose={() => setExportDoc(null)} />

      <ImportSheet
        open={importOpen}
        onClose={() => setImportOpen(false)}
        onOpenBook={(bookId) => navigate(`buku/${bookId}`)}
      />

      <CoverCropDialog
        open={crop !== null}
        source={crop?.source ?? ""}
        onCancel={() => setCrop(null)}
        onApply={(dataUrl) => {
          if (crop) {
            setBookCover(crop.bookId, dataUrl, crop.source);
            toast("Gambar sampul diperbarui.");
          }
          setCrop(null);
        }}
      />

      <input
        ref={fileInputRef}
        type="file"
        accept="image/*"
        hidden
        onChange={async (event) => {
          const file = event.target.files?.[0];
          event.target.value = "";
          const bookId = pendingBookRef.current;
          pendingBookRef.current = null;
          if (!file || !bookId) return;
          try {
            const source = await readFileAsDataUrl(file);
            setCrop({ bookId, source });
          } catch {
            toast("Gambar tidak bisa dibaca.", "danger");
          }
        }}
      />
    </div>
  );
}

export { EASE_OUT, formatDate };
