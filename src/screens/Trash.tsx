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
  | null;

export function TrashScreen() {
  const { data, restoreChapter, purgeChapter, emptyTrash } = useStore();
  const reduced = useReducedMotion();
  const play = useEntranceGate(
    { key: "trash", maxIndex: 3, duration: 300, stagger: 12, tail: 70 },
    reduced,
  );
  const [confirm, setConfirm] = useState<ConfirmState>(null);

  const deleted = useMemo(
    () =>
      data.chapters
        .filter((chapter) => chapter.deletedAt !== null)
        .sort((a, b) => (b.deletedAt ?? 0) - (a.deletedAt ?? 0)),
    [data.chapters],
  );

  return (
    <div className="page page--medium">
      <TopBar
        title="Sampah"
        subtitle={`${deleted.length} naskah yang dipindahkan`}
        onBack={() => navigate("pustaka")}
        actions={
          deleted.length > 0 ? (
            <IconAction label="Kosongkan sampah" danger onClick={() => setConfirm({ kind: "empty", count: deleted.length })}>
              <Trash2 size={19} />
            </IconAction>
          ) : null
        }
      />

      <div className="page-body stack">
        {deleted.length === 0 ? (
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
              text="Naskah yang dipindahkan ke sampah akan muncul di sini dan bisa dipulihkan."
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
              Naskah di sini tidak tampil di pustaka. Pemulihan mengembalikannya ke buku asal.
            </p>
            <div className="trash-list">
              {deleted.map((chapter, index) => {
                const book = data.books.find((item) => item.id === chapter.bookId);
                return (
                  <article
                    key={chapter.id}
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
            ? `${confirm.count} naskah dan riwayatnya akan dihapus permanen. Ini tidak bisa dibatalkan.`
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
    </div>
  );
}
