import { useMemo, useState } from "react";
import {
  BookOpen,
  CalendarCheck,
  FileText,
  Flame,
  Pencil,
  Type,
} from "lucide-react";
import { EmptyState } from "../components/EmptyState";
import { Modal } from "../components/Modal";
import { TopBar } from "../components/TopBar";
import {
  EASE_OUT,
  EASE_SOFT,
  EASE_STANDARD,
  barEntranceStyle,
  entranceStyle,
  useAnimatedCount,
  useEntranceGate,
  useReducedMotion,
} from "../lib/motion";
import { navigate } from "../lib/router";
import { useStore } from "../lib/store";
import { countWords, dayKey, daysBack, formatNumber, relative, shortDate } from "../lib/text";
import { toast } from "../lib/toast";
import { orderedChapters } from "../lib/export";

function streakOf(daily: Map<string, number>): number {
  let cursor = new Date();
  cursor.setHours(12, 0, 0, 0);
  if ((daily.get(dayKey(cursor)) ?? 0) <= 0) cursor.setDate(cursor.getDate() - 1);
  let streak = 0;
  for (let i = 0; i < 36_500; i += 1) {
    if ((daily.get(dayKey(cursor)) ?? 0) <= 0) break;
    streak += 1;
    cursor.setDate(cursor.getDate() - 1);
  }
  return streak;
}

function weekdayShort(key: string): string {
  const [year, month, day] = key.split("-").map(Number);
  return new Intl.DateTimeFormat("id-ID", { weekday: "short" }).format(new Date(year, month - 1, day, 12));
}

function heatLevel(words: number, goal: number): number {
  if (words <= 0) return 0;
  if (words >= goal) return 4;
  if (words >= goal * 0.6) return 3;
  if (words >= goal * 0.3) return 2;
  return 1;
}

export function StatsScreen() {
  const { data, updateSettings, openChapter } = useStore();
  const reduced = useReducedMotion();
  const play = useEntranceGate(
    { key: "stats", maxIndex: 6, duration: 320, stagger: 16, tail: 80 },
    reduced,
  );
  const [goalOpen, setGoalOpen] = useState(false);
  const [goalInput, setGoalInput] = useState("");
  const [goalError, setGoalError] = useState("");

  const settings = data.settings;
  const dailyMap = useMemo(() => {
    const map = new Map<string, number>();
    for (const day of data.daily) map.set(day.date, day.words);
    return map;
  }, [data.daily]);

  const activeBooks = useMemo(() => data.books.filter((book) => book.deletedAt === null), [data.books]);
  const activeBookIds = useMemo(() => new Set(activeBooks.map((book) => book.id)), [activeBooks]);
  const activeChapters = useMemo(
    () => data.chapters.filter((chapter) => chapter.deletedAt === null && activeBookIds.has(chapter.bookId)),
    [data.chapters, activeBookIds],
  );
  const todayWords = dailyMap.get(dayKey()) ?? 0;
  const animatedToday = useAnimatedCount(todayWords, 420, true, reduced);
  const goal = settings.dailyGoal;
  const progress = Math.min(100, Math.round((todayWords / goal) * 100));
  const remaining = Math.max(0, goal - todayWords);

  const streak = useMemo(() => streakOf(dailyMap), [dailyMap]);
  const activeDays = data.daily.filter((day) => day.words > 0).length;
  const totalWords = activeChapters.reduce((sum, chapter) => sum + countWords(chapter.body), 0);

  const week = useMemo(() => daysBack(7).map((key) => ({ key, words: dailyMap.get(key) ?? 0 })), [dailyMap]);
  const weekMax = Math.max(1, ...week.map((day) => day.words));

  const heatDays = useMemo(
    () => daysBack(84).map((key) => ({ key, words: dailyMap.get(key) ?? 0 })),
    [dailyMap],
  );

  const recent = useMemo(
    () =>
      [...activeChapters]
        .sort((a, b) => b.updatedAt - a.updatedAt)
        .slice(0, 5)
        .map((chapter) => ({
          chapter,
          book: activeBooks.find((book) => book.id === chapter.bookId),
        })),
    [activeChapters, activeBooks],
  );

  const statCards = [
    { icon: <Flame size={17} />, title: "Runtutan", value: `${streak} hari`, detail: "hari berisi tulisan" },
    { icon: <CalendarCheck size={17} />, title: "Hari aktif", value: formatNumber(activeDays), detail: "hari ada tulisan" },
    { icon: <Type size={17} />, title: "Total kata", value: formatNumber(totalWords), detail: "seluruh pustaka" },
    { icon: <FileText size={17} />, title: "Naskah", value: formatNumber(activeChapters.length), detail: "aktif" },
    { icon: <BookOpen size={17} />, title: "Buku", value: formatNumber(activeBooks.length), detail: "di rak" },
  ];

  const openGoal = () => {
    setGoalInput(String(settings.dailyGoal));
    setGoalError("");
    setGoalOpen(true);
  };

  const saveGoal = () => {
    const value = Number(goalInput);
    if (!Number.isFinite(value) || !Number.isInteger(value) || value < 50 || value > 10_000) {
      setGoalError("Isi angka 50 sampai 10.000.");
      return;
    }
    updateSettings({ dailyGoal: value });
    setGoalOpen(false);
    toast("Target harian diperbarui.", "success");
  };

  return (
    <div className="page page--medium">
      <TopBar title="Statistik" subtitle="Ritme menulismu" onBack={() => navigate("pustaka")} />

      <div className="page-body stack">
        <section
          className="card card--pad today-card enter"
          style={entranceStyle(play, {
            index: 0,
            from: "BOTTOM",
            distance: 10,
            duration: 300,
            easing: EASE_OUT,
            maxIndex: 6,
            stagger: 16,
          })}
        >
          <div className="today-head">
            <div>
              <p className="today-label">Hari ini</p>
              <p className="today-number">
                {formatNumber(animatedToday)}
                <span className="today-goal"> / {formatNumber(goal)} kata hari ini</span>
              </p>
            </div>
            <button type="button" className="icon-btn" onClick={openGoal} aria-label="Ubah target harian" title="Ubah target harian">
              <Pencil size={17} />
            </button>
          </div>
          <div className="today-bar" role="progressbar" aria-valuemin={0} aria-valuemax={goal} aria-valuenow={todayWords}>
            <div className="today-fill" style={{ width: `${progress}%` }} />
          </div>
          <p className="today-message">
            {todayWords >= goal
              ? "Target hari ini tercapai. Simpan energimu untuk besok."
              : `${formatNumber(remaining)} kata lagi menuju target. Tidak harus selesai hari ini.`}
          </p>
        </section>

        <div className="stat-grid">
          {statCards.map((card, index) => (
            <article
              key={card.title}
              className="card stat-card enter"
              style={entranceStyle(play, {
                index: Math.min(1 + index, 3),
                from: "TOP",
                distance: 10,
                duration: 240,
                easing: EASE_SOFT,
                maxIndex: 6,
                stagger: 16,
              })}
            >
              <span className="stat-icon">{card.icon}</span>
              <span className="stat-title">{card.title}</span>
              <span className="stat-value">{card.value}</span>
              <span className="stat-detail">{card.detail}</span>
            </article>
          ))}
        </div>

        <section
          className="card card--pad week-card enter"
          style={entranceStyle(play, {
            index: 3,
            from: "START",
            distance: 10,
            duration: 240,
            easing: EASE_STANDARD,
            maxIndex: 6,
            stagger: 16,
          })}
        >
          <h2 className="card-title">7 hari terakhir</h2>
          <p className="card-text">Jumlah kata per hari. Batang kosong berarti belum menulis.</p>
          <div className="bars" role="img" aria-label="Grafik batang jumlah kata tujuh hari terakhir">
            {week.map((day, index) => {
              const height = day.words === 0 ? 2 : Math.max(6, Math.round((day.words / weekMax) * 100));
              return (
                <div key={day.key} className="bar-col">
                  <span className="bar-value">{day.words > 0 ? formatNumber(day.words) : ""}</span>
                  <div className="bar-track">
                    <div
                      className="bar"
                      style={{ ...barEntranceStyle(index), height: `${height}%` }}
                      title={`${shortDate(new Date(`${day.key}T12:00:00`).getTime())} · ${formatNumber(day.words)} kata`}
                    />
                  </div>
                  <span className="bar-label">{weekdayShort(day.key)}</span>
                </div>
              );
            })}
          </div>
        </section>

        <section
          className="card card--pad heat-card enter"
          style={entranceStyle(play, {
            index: 4,
            from: "BOTTOM",
            distance: 8,
            duration: 260,
            easing: EASE_OUT,
            scale: 0.985,
            maxIndex: 6,
            stagger: 16,
          })}
        >
          <h2 className="card-title">12 minggu terakhir</h2>
          <p className="card-text">Setiap kotak satu hari. Makin pekat, makin banyak kata.</p>
          <div className="heatmap-wrap">
            <div className="heatmap" role="img" aria-label="Peta panas 84 hari terakhir">
              {heatDays.map((day) => (
                <span
                  key={day.key}
                  className={`heat-cell heat-${heatLevel(day.words, goal)}`}
                  title={`${shortDate(new Date(`${day.key}T12:00:00`).getTime())} · ${formatNumber(day.words)} kata`}
                />
              ))}
            </div>
          </div>
          <div className="heat-legend">
            <span>Sedikit</span>
            <span className="heat-cell heat-0" />
            <span className="heat-cell heat-1" />
            <span className="heat-cell heat-2" />
            <span className="heat-cell heat-3" />
            <span className="heat-cell heat-4" />
            <span>Banyak</span>
          </div>
        </section>

        <div
          className="shelf-head enter"
          style={entranceStyle(play, {
            index: 5,
            from: "START",
            distance: 8,
            duration: 200,
            easing: EASE_STANDARD,
            maxIndex: 6,
            stagger: 16,
          })}
        >
          <h2 className="section-heading">Terakhir disentuh</h2>
        </div>

        {recent.length === 0 ? (
          <EmptyState
            title="Belum ada naskah"
            text="Naskah yang kamu tulis akan muncul di sini."
          />
        ) : (
          <div className="recent-list">
            {recent.map(({ chapter, book }, index) => (
              <button
                key={chapter.id}
                type="button"
                className="card recent-row enter"
                onClick={() => {
                  openChapter(chapter.id);
                  navigate(`tulis/${chapter.id}`);
                }}
                style={entranceStyle(play, {
                  index: 6,
                  from: "START",
                  distance: 8,
                  duration: 220,
                  easing: EASE_SOFT,
                  maxIndex: 6,
                  stagger: 16,
                })}
                data-index={index}
              >
                <span className="recent-info">
                  <span className="recent-title">{chapter.title}</span>
                  <span className="recent-meta">
                    {book?.title ?? "Tanpa buku"} · {formatNumber(countWords(chapter.body))} kata
                  </span>
                </span>
                <span className="recent-time">{relative(chapter.updatedAt)}</span>
              </button>
            ))}
          </div>
        )}

        <p className="hint">
          Total naskah mengikuti buku aktif. Sampah tidak dihitung. Data statistik disimpan di perangkat ini.
        </p>
      </div>

      <Modal
        open={goalOpen}
        onClose={() => setGoalOpen(false)}
        title="Target harian"
        description="Target ini juga dipakai di Setelan dan menentukan warna peta panas."
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setGoalOpen(false)}>
              Batal
            </button>
            <button type="button" className="btn btn-primary" onClick={saveGoal}>
              Simpan
            </button>
          </>
        }
      >
        <label className="field">
          <span className="field-label">Kata per hari</span>
          <input
            className={`input${goalError ? " input--error" : ""}`}
            type="number"
            inputMode="numeric"
            min={50}
            max={10_000}
            step={50}
            value={goalInput}
            onChange={(event) => {
              setGoalInput(event.target.value);
              if (goalError) setGoalError("");
            }}
            autoFocus
          />
          {goalError ? (
            <span className="field-error">{goalError}</span>
          ) : (
            <span className="field-hint">Antara 50 dan 10.000 kata.</span>
          )}
        </label>
      </Modal>
    </div>
  );
}

export { orderedChapters };
