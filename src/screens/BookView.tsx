import { useMemo, useRef, useState } from "react";
import {
  BookOpen,
  Check,
  ChevronRight,
  FilePlus2,
  MoreVertical,
  PenLine,
  Plus,
} from "lucide-react";
import { readFileAsDataUrl } from "../components/BookDialog";
import { BookCover } from "../components/Cover";
import { CoverCropDialog } from "../components/CoverCropDialog";
import { EmptyState } from "../components/EmptyState";
import { ExportSheet } from "../components/ExportSheet";
import { ConfirmDialog, Modal } from "../components/Modal";
import { Menu, MenuItem, MenuLabel, MenuSeparator } from "../components/Menu";
import { IconAction, TopBar } from "../components/TopBar";
import type { ExportDocument } from "../lib/canvas";
import { documentForBook, orderedChapters } from "../lib/export";
import {
  EASE_SOFT,
  EASE_STANDARD,
  SPRING_EASE,
  entranceStyle,
  useEntranceGate,
  useReducedMotion,
} from "../lib/motion";
import { back, navigate } from "../lib/router";
import { useStore, type BookUndo } from "../lib/store";
import { countWords, formatDate, formatNumber, relative, shortDate } from "../lib/text";
import { showSnackbar, toast } from "../lib/toast";
import type { Book, Chapter, Volume } from "../lib/types";

type DialogState =
  | { kind: "chapter"; volumeId?: string | null }
  | { kind: "volume" }
  | { kind: "rename-volume"; volume: Volume }
  | { kind: "delete-volume"; volume: Volume }
  | { kind: "author" }
  | { kind: "move-volume"; chapter: Chapter }
  | { kind: "move-book"; chapter: Chapter }
  | { kind: "trash"; chapter: Chapter }
  | { kind: "delete-book" }
  | null;

export function BookView({ bookId }: { bookId: string }) {
  const store = useStore();
  const {
    data,
    authorFor,
    openChapter,
    addChapter,
    addVolume,
    renameVolume,
    deleteVolume,
    moveVolume,
    moveChapter,
    moveChapterToVolume,
    moveChapterToBook,
    duplicateChapter,
    deleteChapter,
    restoreChapter,
    deleteBook,
    setBookCover,
    removeBookCover,
    updateBook,
  } = store;
  const reduced = useReducedMotion();
  const play = useEntranceGate(
    { key: `book-${bookId}`, maxIndex: 5, duration: 260, stagger: 12, delay: 20, tail: 60 },
    reduced,
  );
  const book = data.books.find((item) => item.id === bookId && item.deletedAt === null);
  const [dialog, setDialog] = useState<DialogState>(null);
  const [exportDoc, setExportDoc] = useState<ExportDocument | null>(null);
  const [crop, setCrop] = useState<{ source: string } | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [dialogTitle, setDialogTitle] = useState("");
  const [chapterVolume, setChapterVolume] = useState<string | null>(null);
  const [authorInput, setAuthorInput] = useState("");

  const structure = useMemo(() => {
    if (!book) return { volumes: [] as Array<{ volume: Volume; chapters: Chapter[] }>, loose: [] as Chapter[] };
    const active = data.chapters.filter((chapter) => chapter.bookId === book.id && chapter.deletedAt === null);
    const byOrder = (a: Chapter, b: Chapter) => a.order - b.order || a.createdAt - b.createdAt;
    const volumes = book.volumes.map((volume) => ({
      volume,
      chapters: active.filter((chapter) => chapter.volumeId === volume.id).sort(byOrder),
    }));
    const loose = active.filter((chapter) => chapter.volumeId === null).sort(byOrder);
    return { volumes, loose };
  }, [book, data.chapters]);

  if (!book) {
    return (
      <div className="page">
        <TopBar title="Buku" onBack={() => navigate("pustaka")} />
        <div className="page-body">
          <EmptyState
            icon={<BookOpen size={26} />}
            title="Buku tidak ditemukan"
            text="Buku ini mungkin sudah dihapus dari perangkat."
            action={
              <button type="button" className="btn btn-primary" onClick={() => navigate("pustaka")}>
                Kembali ke pustaka
              </button>
            }
          />
        </div>
      </div>
    );
  }

  const activeChapters = orderedChapters(data, book);
  const totalWords = activeChapters.reduce((sum, chapter) => sum + countWords(chapter.body), 0);
  const author = authorFor(book);
  const hasCover = Boolean(book.coverImage);
  const hasCoverSource = Boolean(book.coverSource || book.coverImage);
  const otherBooks = data.books.filter((item) => item.id !== book.id && item.deletedAt === null);

  const openDialog = (next: DialogState) => {
    setDialog(next);
    if (next?.kind === "chapter") {
      setDialogTitle("");
      setChapterVolume(next.volumeId ?? null);
    } else if (next?.kind === "volume") {
      setDialogTitle("Bagian baru");
    } else if (next?.kind === "rename-volume") {
      setDialogTitle(next.volume.title);
    } else if (next?.kind === "author") {
      setAuthorInput(book.author);
    }
  };

  const chapterNumbers = new Map<string, { up: boolean; down: boolean }>();
  activeChapters.forEach((chapter, index) => {
    chapterNumbers.set(chapter.id, { up: index > 0, down: index < activeChapters.length - 1 });
  });

  const openEditor = (chapter: Chapter) => {
    openChapter(chapter.id);
    navigate(`tulis/${chapter.id}`);
  };

  const submitChapter = () => {
    const title = dialogTitle.trim() || "Bab tanpa judul";
    const id = addChapter(book.id, chapterVolume, title);
    setDialog(null);
    openChapter(id);
    navigate(`tulis/${id}`);
  };

  let entryIndex = 0;

  return (
    <div className="page page--medium">
      <TopBar
        title={book.title}
        subtitle={`${activeChapters.length} bab · ${formatNumber(totalWords)} kata`}
        onBack={() => back()}
        actions={
          <>
            <IconAction label="Bab baru" onClick={() => openDialog({ kind: "chapter" })}>
              <Plus size={21} />
            </IconAction>
            <Menu label="Menu buku" trigger={<MoreVertical size={19} />}>
              {(close) => (
                <>
                  <MenuLabel>{book.title}</MenuLabel>
                  <MenuItem
                    icon={<PenLine size={15} />}
                    onClick={() => {
                      close();
                      openDialog({ kind: "author" });
                    }}
                  >
                    Ubah penulis buku…
                  </MenuItem>
                  <MenuItem
                    icon={<FilePlus2 size={15} />}
                    onClick={() => {
                      close();
                      openDialog({ kind: "volume" });
                    }}
                  >
                    Tambah bagian
                  </MenuItem>
                  <MenuSeparator />
                  <MenuItem
                    onClick={() => {
                      close();
                      fileInputRef.current?.click();
                    }}
                  >
                    {hasCover ? "Ganti gambar sampul" : "Pasang gambar sampul"}
                  </MenuItem>
                  {hasCoverSource ? (
                    <MenuItem
                      onClick={() => {
                        close();
                        setCrop({ source: book.coverSource || book.coverImage });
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
                      openDialog({ kind: "delete-book" });
                    }}
                  >
                    Hapus buku
                  </MenuItem>
                </>
              )}
            </Menu>
          </>
        }
      />

      <div className="page-body stack">
        <section
          className="card book-hero enter"
          style={entranceStyle(play, {
            index: 0,
            from: "TOP",
            distance: 12,
            duration: 260,
            easing: SPRING_EASE,
            maxIndex: 5,
            stagger: 12,
            delay: 20,
          })}
        >
          <BookCover title={book.title} cover={book.cover} coverImage={book.coverImage} size="lg" />
          <div className="book-hero-info">
            <h2 className="book-hero-title">{book.title}</h2>
            <p className="book-hero-author">{author}</p>
            {book.tags.length > 0 ? (
              <div className="book-tags">
                {book.tags.map((tag) => (
                  <span key={tag} className="tag">
                    {tag}
                  </span>
                ))}
              </div>
            ) : null}
            <p className="book-hero-dates">
              <span>Dibuat {formatDate(book.createdAt)}</span>
              <span>Tersunting {relative(book.updatedAt)}</span>
            </p>
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => openDialog({ kind: "author" })}>
              <PenLine size={15} />
              Ubah penulis
            </button>
          </div>
        </section>

        {activeChapters.length === 0 ? (
          <div
            className="enter"
            style={entranceStyle(play, {
              index: 1,
              from: "START",
              distance: 12,
              duration: 220,
              easing: EASE_STANDARD,
              maxIndex: 5,
              stagger: 12,
              delay: 20,
            })}
          >
            <EmptyState
              icon={<PenLine size={26} />}
              title="Belum ada bab"
              text="Tambahkan bab pertama. Kamu bisa mulai menulis tanpa judul yang rapi."
              action={
                <button type="button" className="btn btn-primary" onClick={() => openDialog({ kind: "chapter" })}>
                  <Plus size={17} />
                  Tulis bab pertama
                </button>
              }
            />
          </div>
        ) : (
          <div className="entry-list">
            {structure.volumes.map(({ volume, chapters }, volumeIndex) => (
              <section key={volume.id} className="volume-group">
                <div
                  className="volume-head enter"
                  style={entranceStyle(play, {
                    index: Math.min(entryIndex + 1, 5),
                    from: "START",
                    distance: 8,
                    duration: 200,
                    easing: EASE_STANDARD,
                    maxIndex: 5,
                    stagger: 12,
                    delay: 20,
                  })}
                >
                  <div className="volume-title-wrap">
                    <h3 className="volume-title">{volume.title}</h3>
                    <span className="volume-count">{chapters.length} bab</span>
                  </div>
                  <div className="volume-actions">
                    <button
                      type="button"
                      className="btn btn-ghost btn-sm"
                      onClick={() => {
                        setDialog({ kind: "chapter", volumeId: volume.id });
                        setDialogTitle("");
                        setChapterVolume(volume.id);
                      }}
                    >
                      <Plus size={15} />
                      Bab
                    </button>
                    <Menu label={`Menu bagian ${volume.title}`} trigger={<MoreVertical size={17} />}>
                      {(close) => (
                        <>
                          <MenuItem
                            disabled={volumeIndex === 0}
                            onClick={() => {
                              close();
                              moveVolume(book.id, volume.id, -1);
                            }}
                          >
                            Naikkan bagian
                          </MenuItem>
                          <MenuItem
                            disabled={volumeIndex === book.volumes.length - 1}
                            onClick={() => {
                              close();
                              moveVolume(book.id, volume.id, 1);
                            }}
                          >
                            Turunkan bagian
                          </MenuItem>
                          <MenuSeparator />
                          <MenuItem
                            onClick={() => {
                              close();
                              openDialog({ kind: "rename-volume", volume });
                            }}
                          >
                            Ganti nama bagian
                          </MenuItem>
                          <MenuItem
                            danger
                            onClick={() => {
                              close();
                              openDialog({ kind: "delete-volume", volume });
                            }}
                          >
                            Hapus bagian
                          </MenuItem>
                        </>
                      )}
                    </Menu>
                  </div>
                </div>
                {chapters.map((chapter, index) => {
                  entryIndex += 1;
                  return renderChapterRow(chapter, index, chapters.length, entryIndex);
                })}
              </section>
            ))}

            {structure.loose.length > 0 ? (
              <section className="volume-group volume-group--loose">
                {structure.volumes.length > 0 ? (
                  <div
                    className="volume-head enter"
                    style={entranceStyle(play, {
                      index: Math.min(entryIndex + 1, 5),
                      from: "START",
                      distance: 8,
                      duration: 200,
                      easing: EASE_STANDARD,
                      maxIndex: 5,
                      stagger: 12,
                      delay: 20,
                    })}
                  >
                    <div className="volume-title-wrap">
                      <h3 className="volume-title">Tanpa bagian</h3>
                      <span className="volume-count">{structure.loose.length} bab</span>
                    </div>
                  </div>
                ) : null}
                {structure.loose.map((chapter, index) => {
                  entryIndex += 1;
                  return renderChapterRow(chapter, index, structure.loose.length, entryIndex);
                })}
              </section>
            ) : null}
          </div>
        )}

        <button
          type="button"
          className="btn btn-secondary add-chapter-btn enter"
          onClick={() => openDialog({ kind: "chapter" })}
          style={entranceStyle(play, {
            index: 5,
            from: "BOTTOM",
            distance: 8,
            duration: 200,
            easing: EASE_STANDARD,
            maxIndex: 5,
            stagger: 12,
            delay: 20,
          })}
        >
          <Plus size={17} />
          Tambah bab
        </button>
      </div>

      {/* Dialog tambah bab */}
      <Modal
        open={dialog?.kind === "chapter"}
        onClose={() => setDialog(null)}
        title="Bab baru"
        description="Judul boleh dikosongkan. Kamu bisa mengubahnya nanti."
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setDialog(null)}>
              Batal
            </button>
            <button type="button" className="btn btn-primary" onClick={submitChapter}>
              Tulis
            </button>
          </>
        }
      >
        <div className="stack-sm">
          <label className="field">
            <span className="field-label">Judul bab</span>
            <input
              className="input"
              value={dialogTitle}
              onChange={(event) => setDialogTitle(event.target.value)}
              placeholder="Bab tanpa judul"
              autoFocus
            />
          </label>
          {book.volumes.length > 0 ? (
            <label className="field">
              <span className="field-label">Bagian</span>
              <select
                className="select"
                value={chapterVolume ?? ""}
                onChange={(event) => setChapterVolume(event.target.value || null)}
              >
                <option value="">Tanpa bagian</option>
                {book.volumes.map((volume) => (
                  <option key={volume.id} value={volume.id}>
                    {volume.title}
                  </option>
                ))}
              </select>
            </label>
          ) : null}
        </div>
      </Modal>

      {/* Dialog tambah bagian */}
      <Modal
        open={dialog?.kind === "volume"}
        onClose={() => setDialog(null)}
        title="Tambah bagian"
        description="Bagian mengelompokkan bab di dalam buku, misalnya Bab I dan Bab II."
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setDialog(null)}>
              Batal
            </button>
            <button
              type="button"
              className="btn btn-primary"
              onClick={() => {
                addVolume(book.id, dialogTitle);
                setDialog(null);
              }}
            >
              Tambah
            </button>
          </>
        }
      >
        <label className="field">
          <span className="field-label">Nama bagian</span>
          <input
            className="input"
            value={dialogTitle}
            onChange={(event) => setDialogTitle(event.target.value)}
            placeholder="Bagian baru"
            autoFocus
          />
        </label>
      </Modal>

      {/* Dialog ganti nama bagian */}
      <Modal
        open={dialog?.kind === "rename-volume"}
        onClose={() => setDialog(null)}
        title="Ganti nama bagian"
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setDialog(null)}>
              Batal
            </button>
            <button
              type="button"
              className="btn btn-primary"
              onClick={() => {
                if (dialog?.kind === "rename-volume") renameVolume(book.id, dialog.volume.id, dialogTitle);
                setDialog(null);
              }}
            >
              Simpan
            </button>
          </>
        }
      >
        <label className="field">
          <span className="field-label">Nama bagian</span>
          <input
            className="input"
            value={dialogTitle}
            onChange={(event) => setDialogTitle(event.target.value)}
            autoFocus
          />
        </label>
      </Modal>

      <ConfirmDialog
        open={dialog?.kind === "delete-volume"}
        title={dialog?.kind === "delete-volume" ? `Hapus bagian “${dialog.volume.title}”?` : "Hapus bagian?"}
        message="Bab di dalamnya tidak ikut terhapus; bab itu dipindah ke luar bagian."
        confirmLabel="Hapus bagian"
        onClose={() => setDialog(null)}
        onConfirm={() => {
          if (dialog?.kind === "delete-volume") {
            deleteVolume(book.id, dialog.volume.id);
            toast("Bagian dihapus.");
          }
        }}
      />

      {/* Dialog penulis */}
      <Modal
        open={dialog?.kind === "author"}
        onClose={() => setDialog(null)}
        title="Ubah penulis buku"
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setDialog(null)}>
              Batal
            </button>
            <button
              type="button"
              className="btn btn-primary"
              onClick={() => {
                updateBook(book.id, {
                  title: book.title,
                  author: authorInput,
                  tags: book.tags,
                  cover: book.cover,
                  coverImage: book.coverImage,
                  coverSource: book.coverSource,
                });
                setDialog(null);
                toast("Penulis buku diperbarui.");
              }}
            >
              Simpan
            </button>
          </>
        }
      >
        <label className="field">
          <span className="field-label">Nama penulis (opsional)</span>
          <input
            className="input"
            value={authorInput}
            onChange={(event) => setAuthorInput(event.target.value)}
            placeholder={data.settings.profile.penName.trim() || "Nama pena dari profil"}
            autoFocus
          />
          <span className="field-hint">
            Kosongkan untuk memakai nama pena profil
            {data.settings.profile.penName.trim() ? ` (${data.settings.profile.penName.trim()})` : " (belum diisi)"}.
          </span>
        </label>
      </Modal>

      {/* Dialog pindah bagian */}
      <Modal
        open={dialog?.kind === "move-volume"}
        onClose={() => setDialog(null)}
        title="Pindah bagian"
        description={dialog?.kind === "move-volume" ? `Pilih bagian untuk “${dialog.chapter.title}”.` : undefined}
      >
        <div className="option-list">
          {[{ id: null as string | null, title: "Tanpa bagian" }, ...book.volumes.map((volume) => ({ id: volume.id as string | null, title: volume.title }))].map(
            (option) => {
              const selected = dialog?.kind === "move-volume" && dialog.chapter.volumeId === option.id;
              return (
                <button
                  key={option.id ?? "none"}
                  type="button"
                  className={`option-row${selected ? " option-row--selected" : ""}`}
                  onClick={() => {
                    if (dialog?.kind === "move-volume") {
                      moveChapterToVolume(dialog.chapter.id, option.id);
                      setDialog(null);
                      toast("Bab dipindahkan.");
                    }
                  }}
                >
                  <span>{option.title}</span>
                  {selected ? <Check size={16} /> : null}
                </button>
              );
            },
          )}
        </div>
      </Modal>

      {/* Dialog pindah buku */}
      <Modal
        open={dialog?.kind === "move-book"}
        onClose={() => setDialog(null)}
        title="Pindah ke buku lain"
        description={dialog?.kind === "move-book" ? `Pilih buku tujuan untuk “${dialog.chapter.title}”.` : undefined}
      >
        {otherBooks.length === 0 ? (
          <p className="dialog-message">Belum ada buku lain. Buat buku baru dari Pustaka dulu.</p>
        ) : (
          <div className="option-list">
            {otherBooks.map((target) => (
              <button
                key={target.id}
                type="button"
                className="option-row"
                onClick={() => {
                  if (dialog?.kind === "move-book") {
                    moveChapterToBook(dialog.chapter.id, target.id);
                    setDialog(null);
                    toast(`Bab dipindahkan ke ${target.title}.`);
                  }
                }}
              >
                <span>{target.title}</span>
                <ChevronRight size={16} />
              </button>
            ))}
          </div>
        )}
      </Modal>

      <ConfirmDialog
        open={dialog?.kind === "trash"}
        title="Pindahkan ke sampah?"
        message={
          dialog?.kind === "trash"
            ? `Naskah “${dialog.chapter.title}” bisa dipulihkan dari Sampah di Setelan.`
            : ""
        }
        confirmLabel="Pindahkan"
        onClose={() => setDialog(null)}
        onConfirm={() => {
          if (dialog?.kind === "trash") {
            const chapter = dialog.chapter;
            deleteChapter(chapter.id);
            showSnackbar({
              message: `Bab “${chapter.title}” dipindahkan ke sampah.`,
              actionLabel: "Urungkan",
              onAction: () => {
                restoreChapter(chapter.id);
                toast("Bab dikembalikan.");
              },
            });
          }
        }}
      />

      <ConfirmDialog
        open={dialog?.kind === "delete-book"}
        title={`Hapus “${book.title}”?`}
        message="Buku beserta bab dan riwayatnya akan dipindahkan ke Sampah. Kamu bisa memulihkannya nanti."
        confirmLabel="Hapus buku"
        onClose={() => setDialog(null)}
        onConfirm={() => {
          const undo: BookUndo | null = deleteBook(book.id);
          navigate("pustaka");
          if (undo) {
            showSnackbar({
              message: `Buku “${book.title}” dipindahkan ke Sampah.`,
              actionLabel: "Urungkan",
              onAction: () => {
                store.restoreBook(undo);
                toast("Buku dikembalikan.");
              },
            });
          }
        }}
      />

      <ExportSheet open={exportDoc !== null} doc={exportDoc} onClose={() => setExportDoc(null)} />

      <CoverCropDialog
        open={crop !== null}
        source={crop?.source ?? ""}
        onCancel={() => setCrop(null)}
        onApply={(dataUrl) => {
          setBookCover(book.id, dataUrl, crop?.source);
          setCrop(null);
          toast("Gambar sampul diperbarui.");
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
          if (!file) return;
          try {
            const source = await readFileAsDataUrl(file);
            setCrop({ source });
          } catch {
            toast("Gambar tidak bisa dibaca.", "danger");
          }
        }}
      />
    </div>
  );

  function renderChapterRow(chapter: Chapter, index: number, count: number, orderIndex: number) {
    const words = countWords(chapter.body);
    const numbers = {
      up: orderIndex > 1,
      down: orderIndex < activeChapters.length,
    };
    void index;
    void count;
    void chapterNumbers;
    return (
      <article
        key={chapter.id}
        className="card chapter-row enter"
        style={entranceStyle(play, {
          index: Math.min(orderIndex, 5),
          from: "END",
          distance: 10,
          duration: 220,
          easing: EASE_SOFT,
          maxIndex: 5,
          stagger: 12,
          delay: 20,
        })}
      >
        <button type="button" className="chapter-row-main" onClick={() => openEditor(chapter)}>
          <span className="chapter-info">
            <span className="chapter-title">{chapter.title}</span>
            <span className="chapter-meta">
              {formatNumber(words)} kata · {relative(chapter.updatedAt)}
            </span>
          </span>
          <ChevronRight size={18} className="chapter-chevron" />
        </button>
        <div onClick={(event) => event.stopPropagation()}>
          <Menu label={`Menu bab ${chapter.title}`} trigger={<MoreVertical size={18} />}>
            {(close) => (
              <>
                <MenuItem
                  disabled={!numbers.up}
                  onClick={() => {
                    close();
                    moveChapter(chapter.id, -1);
                  }}
                >
                  Naikkan
                </MenuItem>
                <MenuItem
                  disabled={!numbers.down}
                  onClick={() => {
                    close();
                    moveChapter(chapter.id, 1);
                  }}
                >
                  Turunkan
                </MenuItem>
                <MenuSeparator />
                <MenuItem
                  onClick={() => {
                    close();
                    setDialog({ kind: "move-volume", chapter });
                  }}
                >
                  Pindah bagian
                </MenuItem>
                <MenuItem
                  onClick={() => {
                    close();
                    setDialog({ kind: "move-book", chapter });
                  }}
                >
                  Pindah ke buku lain…
                </MenuItem>
                <MenuItem
                  onClick={() => {
                    close();
                    const id = duplicateChapter(chapter.id);
                    if (id) toast("Bab diduplikat.");
                  }}
                >
                  Duplikat
                </MenuItem>
                <MenuSeparator />
                <MenuItem
                  danger
                  onClick={() => {
                    close();
                    setDialog({ kind: "trash", chapter });
                  }}
                >
                  Pindahkan ke sampah
                </MenuItem>
              </>
            )}
          </Menu>
        </div>
      </article>
    );
  }
}

export { shortDate };
export type { Book };
