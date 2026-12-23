import { useMemo, useState } from "react";
import { RotateCcw, Trash2 } from "lucide-react";
import { EmptyState } from "../components/EmptyState";
import { ConfirmDialog } from "../components/Modal";
import { IconAction, TopBar } from "../components/TopBar";
import {
  SPRING_EASE,
  EASE_SOFT,
  entranceStyle,
  useEntranceGate,
  useReducedMotion,
} from "../lib/motion";
import { navigate } from "../lib/router";
import { useStore } from "../lib/store";
import { relative, snippet } from "../lib/text";
import { toast } from "../lib/toast";

type ConfirmState =
  | { kind: "empty"; count: number }
  | { kind: "purge"; chapterId: string; title: string }
  | { kind: "purge-book"; bookId: string; title: string }
  | null;

export function TrashScreen() {
  const { data, restoreBookById, purgeBook, restoreChapter, purgeChapter, emptyTrash } = useStore();
  const reduced = useReducedMotion();
  const play = useEntranceGate(
    { key: "trash", maxIndex: 3, duration: 300, stagger: 12, tail: 70 },
    reduced,
  );
  const [confirm, setConfirm] = useState<ConfirmState>(null);

  const activeBookIds = useMemo(
    () => new Set(data.books.filter((book) => book.deletedAt === null).map((book) => book.id)),
    [data.books],
  );
  const deletedBooks = useMemo(
    () =>
      data.books
        .filter((book) => book.deletedAt !== null)
        .sort((a, b) => (b.deletedAt ?? 0) - (a.deletedAt ?? 0)),
    [data.books],
  );
  const deletedBookIds = useMemo(() => new Set(deletedBooks.map((book) => book.id)), [deletedBooks]);
  const deletedChapters = useMemo(
    () =>
      data.chapters
        .filter(
          (chapter) =>
            chapter.deletedAt !== null &&
            !deletedBookIds.has(chapter.bookId) &&
            (activeBookIds.has(chapter.bookId) ||
              !data.books.some((book) => book.id === chapter.bookId)),
        )
        .sort((a, b) => (b.deletedAt ?? 0) - (a.deletedAt ?? 0)),
    [data.chapters, data.books, deletedBookIds, activeBookIds],
  );
  const total = deletedBooks.length + deletedChapters.length;

  return (
    <div className="page page--medium">
      <TopBar
        title="Sampah"
        subtitle={`${total} item yang dipindahkan`}
        onBack={() => navigate("pustaka")}
        actions={
          total > 0 ? (
            <IconAction label="Kosongkan sampah" danger onClick={() => setConfirm({ kind: "empty", count: total })}>
              <Trash2 size={19} />
            </IconAction>
          ) : null
        }
      />

      <div className="page-body stack">
        {total === 0 ? (
          <div
            className="enter"
            style={entranceStyle(play, {
              index: 0,
              from: "TOP",
              distance: 12,
              duration: 300,
              easing: SPRING_EASE,
              maxIndex: 3,
              stagger: 12,
            })}
          >
            <EmptyState
              icon={<Trash2 size={26} />}
              title="Sampah kosong"
              text="Buku atau naskah yang dipindahkan ke sampah akan muncul di sini dan bisa dipulihkan."
              action={
                <button type="button" className="btn btn-primary" onClick={() => navigate("pustaka")}>
                  Kembali
                </button>
              }
            />
          </div>
        ) : (
          <>
            <p
              className="card card--pad trash-note enter"
              style={entranceStyle(play, {
                index: 0,
                from: "TOP",
                distance: 8,
                duration: 220,
                easing: EASE_SOFT,
                maxIndex: 3,
                stagger: 12,
              })}
            >
              Buku dan naskah di sini tidak tampil di pustaka. Pemulihan mengembalikannya seperti semula.
            </p>
            <div className="trash-list">
              {deletedBooks.map((book, index) => {
                const chapterCount = data.chapters.filter((chapter) => chapter.bookId === book.id).length;
                return (
                  <article
                    key={`book-${book.id}`}
                    className="card trash-row enter"
                    style={entranceStyle(play, {
                      index: Math.min(index + 1, 3),
                      from: "TOP",
                      distance: 14,
                      duration: 300,
                      easing: SPRING_EASE,
                      maxIndex: 3,
                      stagger: 12,
                    })}
                  >
                    <div className="trash-info">
                      <h3 className="trash-title">{book.title || "Tanpa judul"}</h3>
                      <p className="trash-meta">
                        Buku · {chapterCount} bab · {relative(book.deletedAt ?? book.updatedAt)}
                      </p>
                    </div>
                    <div className="trash-actions">
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        onClick={() => {
                          restoreBookById(book.id);
                          toast(`Buku “${book.title || "Tanpa judul"}” dikembalikan.`, "success");
                        }}
                      >
                        <RotateCcw size={15} />
                        Pulihkan
                      </button>
                      <button
                        type="button"
                        className="btn btn-danger-text btn-sm"
                        onClick={() =>
                          setConfirm({
                            kind: "purge-book",
                            bookId: book.id,
                            title: book.title || "Tanpa judul",
                          })
                        }
                      >
                        Hapus permanen
                      </button>
                    </div>
                  </article>
                );
              })}
              {deletedChapters.map((chapter, index) => {
                const book = data.books.find((item) => item.id === chapter.bookId);
                return (
                  <article
                    key={`chapter-${chapter.id}`}
                    className="card trash-row enter"
                    style={entranceStyle(play, {
                      index: Math.min(index + 1 + deletedBooks.length, 3),
                      from: "TOP",
                      distance: 14,
                      duration: 300,
                      easing: SPRING_EASE,
                      maxIndex: 3,
                      stagger: 12,
                    })}
                  >
                    <div className="trash-info">
                      <h3 className="trash-title">{chapter.title}</h3>
                      <p className="trash-meta">
                        {book?.title ?? "Buku terhapus"} · {relative(chapter.deletedAt ?? chapter.updatedAt)}
                      </p>
                      <p className="trash-snippet">{snippet(chapter.body, 110) || "Naskah kosong."}</p>
                    </div>
                    <div className="trash-actions">
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        onClick={() => {
                          restoreChapter(chapter.id);
                          toast(`Naskah dikembalikan ke ${book?.title ?? "buku asal"}.`, "success");
                        }}
                      >
                        <RotateCcw size={15} />
                        Pulihkan
                      </button>
                      <button
                        type="button"
                        className="btn btn-danger-text btn-sm"
                        onClick={() => setConfirm({ kind: "purge", chapterId: chapter.id, title: chapter.title })}
                      >
                        Hapus permanen
                      </button>
                    </div>
                  </article>
                );
              })}
            </div>
          </>
        )}
      </div>

      <ConfirmDialog
        open={confirm?.kind === "empty"}
        title="Kosongkan sampah?"
        message={
          confirm?.kind === "empty"
            ? `${confirm.count} item (buku dan naskah) beserta riwayatnya akan dihapus permanen. Ini tidak bisa dibatalkan.`
            : ""
        }
        confirmLabel="Kosongkan"
        onClose={() => setConfirm(null)}
        onConfirm={() => {
          emptyTrash();
          toast("Sampah dikosongkan.");
        }}
      />

      <ConfirmDialog
        open={confirm?.kind === "purge"}
        title="Hapus permanen?"
        message={
          confirm?.kind === "purge"
            ? `“${confirm.title}” dan riwayatnya akan hilang selamanya. Ini tidak bisa dibatalkan.`
            : ""
        }
        confirmLabel="Hapus permanen"
        onClose={() => setConfirm(null)}
        onConfirm={() => {
          if (confirm?.kind === "purge") {
            purgeChapter(confirm.chapterId);
            toast("Naskah dihapus permanen.");
          }
        }}
      />

      <ConfirmDialog
        open={confirm?.kind === "purge-book"}
        title="Hapus permanen?"
        message={
          confirm?.kind === "purge-book"
            ? `Buku “${confirm.title}” beserta semua bab dan riwayatnya akan hilang selamanya. Ini tidak bisa dibatalkan.`
            : ""
        }
        confirmLabel="Hapus permanen"
        onClose={() => setConfirm(null)}
        onConfirm={() => {
          if (confirm?.kind === "purge-book") {
            purgeBook(confirm.bookId);
            toast("Buku dihapus permanen.");
          }
        }}
      />
    </div>
  );
}
