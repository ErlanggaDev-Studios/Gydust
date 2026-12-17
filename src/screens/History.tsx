import { useMemo, useState } from "react";
import { History as HistoryIcon, Plus, RotateCcw } from "lucide-react";
import { EmptyState } from "../components/EmptyState";
import { ConfirmDialog, Modal } from "../components/Modal";
import { IconAction, TopBar } from "../components/TopBar";
import { diffLines, diffStats } from "../lib/diff";
import {
  EASE_OUT,
  EASE_SOFT,
  EASE_STANDARD,
  entranceStyle,
  useEntranceGate,
  useReducedMotion,
} from "../lib/motion";
import { back, navigate } from "../lib/router";
import { useStore } from "../lib/store";
import { countWords, formatNumber, relative, shortDate, snippet, timeOnly } from "../lib/text";
import { toast } from "../lib/toast";
import type { Snapshot, SnapshotKind } from "../lib/types";

const KIND_LABEL: Record<SnapshotKind, string> = {
  manual: "MANUAL",
  "sebelum-pulih": "SEBELUM PULIH",
  "sebelum-ganti": "SEBELUM GANTI",
  konflik: "KONFLIK",
  auto: "OTOMATIS",
};

const MAX_DIFF_ROWS = 350;

export function HistoryScreen({ chapterId }: { chapterId: string }) {
  const { data, manualSnapshot, restoreSnapshot } = useStore();
  const reduced = useReducedMotion();
  const play = useEntranceGate(
    { key: `history-${chapterId}`, maxIndex: 5, duration: 260, stagger: 12, tail: 60 },
    reduced,
  );
  const chapter = data.chapters.find((item) => item.id === chapterId);
  const [selected, setSelected] = useState<Snapshot | null>(null);
  const [restoreTarget, setRestoreTarget] = useState<Snapshot | null>(null);

  const snapshots = useMemo(
    () =>
      data.snapshots
        .filter((snapshot) => snapshot.chapterId === chapterId)
        .sort((a, b) => b.createdAt - a.createdAt),
    [data.snapshots, chapterId],
  );

  const diff = useMemo(() => {
    if (!selected || !chapter) return { rows: [], stats: { added: 0, removed: 0 } };
    const rows = diffLines(selected.body, chapter.body);
    return { rows, stats: diffStats(rows) };
  }, [selected, chapter]);

  if (!chapter) {
    return (
      <div className="page">
        <TopBar title="Riwayat" onBack={() => navigate("pustaka")} />
        <div className="page-body">
          <EmptyState
            icon={<HistoryIcon size={26} />}
            title="Naskah tidak ditemukan"
            text="Riwayat hanya tersedia untuk naskah yang masih ada."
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

  const words = countWords(chapter.body);
  const visibleRows = diff.rows.slice(0, MAX_DIFF_ROWS);
  const truncated = diff.rows.length > MAX_DIFF_ROWS;

  return (
    <div className="page page--narrow">
      <TopBar
        title="Riwayat"
        subtitle={chapter.title}
        onBack={() => navigate(`tulis/${chapter.id}`)}
        actions={
          <IconAction
            label="Simpan versi"
            onClick={() => {
              manualSnapshot(chapter.id);
              toast("Versi disimpan.", "success");
            }}
          >
            <Plus size={21} />
          </IconAction>
        }
      />

      <div className="page-body stack">
        <section
          className="card card--pad now-card enter"
          style={entranceStyle(play, {
            index: 0,
            from: "BOTTOM",
            distance: 10,
            duration: 260,
            easing: EASE_OUT,
            maxIndex: 5,
            stagger: 12,
          })}
        >
          <span className="version-kind version-kind--now">VERSI SEKARANG</span>
          <p className="now-title">{chapter.title}</p>
          <p className="now-meta">
            {relative(chapter.updatedAt)} · {formatNumber(words)} kata
          </p>
          <p className="now-snippet">{snippet(chapter.body, 180) || "Naskah masih kosong."}</p>
        </section>

        <div
          className="shelf-head enter"
          style={entranceStyle(play, {
            index: 1,
            from: "START",
            distance: 8,
            duration: 200,
            easing: EASE_STANDARD,
            maxIndex: 5,
            stagger: 12,
          })}
        >
          <h2 className="section-heading">Versi tersimpan</h2>
          <span className="shelf-count">{snapshots.length} versi · manual selalu disimpan</span>
        </div>

        {snapshots.length === 0 ? (
          <div
            className="enter"
            style={entranceStyle(play, {
              index: 2,
              from: "START",
              distance: 10,
              duration: 220,
              easing: EASE_SOFT,
              maxIndex: 5,
              stagger: 12,
            })}
          >
            <EmptyState
              icon={<HistoryIcon size={26} />}
              title="Belum ada versi lain"
              text="Versi dibuat saat naskah dibuka, setiap dua menit saat menulis, dan saat kamu menekan +."
              action={
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => {
                    manualSnapshot(chapter.id);
                    toast("Versi disimpan.", "success");
                  }}
                >
                  <Plus size={17} />
                  Simpan versi sekarang
                </button>
              }
            />
          </div>
        ) : (
          <div className="version-list">
            {snapshots.map((snapshot, index) => (
              <button
                key={snapshot.id}
                type="button"
                className="card version-card enter"
                onClick={() => setSelected(snapshot)}
                style={entranceStyle(play, {
                  index: Math.min(index + 2, 5),
                  from: "START",
                  distance: 10,
                  duration: 210,
                  easing: EASE_SOFT,
                  maxIndex: 5,
                  stagger: 12,
                })}
              >
                <span className={`version-kind version-kind--${snapshot.kind}`}>
                  {KIND_LABEL[snapshot.kind]}
                </span>
                <span className="version-title">
                  {shortDate(snapshot.createdAt)} · {timeOnly(snapshot.createdAt)}
                </span>
                <span className="version-meta">
                  {formatNumber(countWords(snapshot.body))} kata
                  {snapshot.title && snapshot.title !== chapter.title ? ` · ${snapshot.title}` : ""}
                </span>
                <span className="version-snippet">{snippet(snapshot.body, 110) || "Naskah kosong."}</span>
              </button>
            ))}
          </div>
        )}
      </div>

      <Modal
        open={selected !== null}
        onClose={() => setSelected(null)}
        title="Bandingkan versi"
        description={
          selected
            ? `${shortDate(selected.createdAt)} ${timeOnly(selected.createdAt)} · +${diff.stats.added} / −${diff.stats.removed} baris terhadap versi sekarang`
            : undefined
        }
        size="lg"
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setSelected(null)}>
              Tutup
            </button>
            <button
              type="button"
              className="btn btn-primary"
              onClick={() => {
                if (selected) setRestoreTarget(selected);
                setSelected(null);
              }}
            >
              Pulihkan
            </button>
          </>
        }
      >
        <div className="diff" role="table" aria-label="Perbedaan versi">
          {visibleRows.map((row, index) => (
            <div key={`${index}-${row.kind}`} className={`diff-row diff-row--${row.kind}`} role="row">
              <span className="diff-gutter">{row.kind === "add" ? "+" : row.kind === "remove" ? "−" : " "}</span>
              <span className="diff-text">{row.text || "\u200b"}</span>
            </div>
          ))}
          {truncated ? (
            <p className="hint diff-more">
              Menampilkan {MAX_DIFF_ROWS} dari {diff.rows.length} baris. Pulihkan untuk melihat seluruh isi.
            </p>
          ) : null}
        </div>
      </Modal>

      <ConfirmDialog
        open={restoreTarget !== null}
        title="Pulihkan versi ini?"
        message="Isi naskah sekarang akan diganti. Versi saat ini tetap disimpan sebagai “sebelum pulih”."
        confirmLabel="Pulihkan"
        cancelLabel="Batal"
        onClose={() => setRestoreTarget(null)}
        onConfirm={() => {
          if (restoreTarget) {
            restoreSnapshot(restoreTarget.id);
            toast("Versi dipulihkan.", "success");
          }
        }}
      />
    </div>
  );
}

export { RotateCcw, back };
