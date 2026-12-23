import { useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { BookOpen, Search as SearchIcon, X } from "lucide-react";
import { BookCover } from "../components/Cover";
import { EmptyState } from "../components/EmptyState";
import { ConfirmDialog } from "../components/Modal";
import { TopBar } from "../components/TopBar";
import {
  EASE_OUT,
  EASE_SOFT,
  EASE_STANDARD,
  entranceStyle,
  useEntranceGate,
  useReducedMotion,
} from "../lib/motion";
import { spansAfterReplace } from "../lib/richtext";
import { navigate, useRoute } from "../lib/router";
import { useStore } from "../lib/store";
import { countWords, formatNumber, relative, snippet } from "../lib/text";
import { showSnackbar, toast } from "../lib/toast";
import type { AppData, Book, Chapter, StyleSpan } from "../lib/types";
import { orderedChapters } from "../lib/export";

interface Hit {
  chapter: Chapter;
  book: Book;
  count: number;
  firstIndex: number;
  matchLength: number;
}

interface Compiled {
  regex: RegExp | null;
  error: string;
}

function escapeRegex(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

function compile(query: string, useRegex: boolean, caseSensitive: boolean): Compiled {
  if (!query) return { regex: null, error: "" };
  const flags = caseSensitive ? "g" : "gi";
  if (useRegex) {
    let regex: RegExp;
    let probe: RegExp;
    try {
      regex = new RegExp(query, flags);
      probe = new RegExp(query, caseSensitive ? "" : "i");
    } catch {
      return { regex: null, error: "Pola regex tidak valid. Periksa tanda kurung dan garis miring." };
    }
    if (probe.test("")) {
      return { regex: null, error: "Pola tidak boleh cocok dengan teks kosong, misalnya .*" };
    }
    return { regex, error: "" };
  }
  return { regex: new RegExp(escapeRegex(query), flags), error: "" };
}

function firstMatch(regex: RegExp, body: string): { index: number; length: number } | null {
  const scan = new RegExp(regex.source, regex.flags.includes("g") ? regex.flags : `${regex.flags}g`);
  const match = scan.exec(body);
  if (!match || match[0].length === 0) return null;
  return { index: match.index, length: match[0].length };
}

function countMatches(regex: RegExp, body: string): number {
  const scan = new RegExp(regex.source, regex.flags.includes("g") ? regex.flags : `${regex.flags}g`);
  let count = 0;
  for (;;) {
    const match = scan.exec(body);
    if (!match) break;
    if (match[0].length === 0) {
      scan.lastIndex += 1;
      continue;
    }
    count += 1;
    if (count >= 500) break;
  }
  return count;
}

function highlightedSnippet(body: string, first: { index: number; length: number }, regex: RegExp): ReactNode {
  const flat = body.replace(/\s+/g, " ");
  // Petakan indeks pada teks asli ke teks datar supaya sorotan tetap tepat.
  const start = Math.max(0, first.index - 55);
  const end = Math.min(body.length, first.index + first.length + 95);
  const raw = body.slice(start, end).replace(/\s+/g, " ");
  const prefix = start > 0 ? "…" : "";
  const suffix = end < body.length ? "…" : "";
  const scoped = new RegExp(regex.source, regex.flags.includes("g") ? regex.flags : `${regex.flags}g`);
  const parts: ReactNode[] = [];
  let cursor = 0;
  let index = 0;
  for (;;) {
    const match = scoped.exec(raw);
    if (!match) break;
    if (match[0].length === 0) {
      scoped.lastIndex += 1;
      continue;
    }
    if (match.index > cursor) parts.push(raw.slice(cursor, match.index));
    parts.push(<mark key={index}>{match[0]}</mark>);
    index += 1;
    cursor = match.index + match[0].length;
  }
  if (cursor < raw.length) parts.push(raw.slice(cursor));
  void flat;
  return (
    <>
      {prefix}
      {parts}
      {suffix}
    </>
  );
}

function chaptersInScope(data: AppData, bookFilter: string, tagFilter: string | null): Array<{ chapter: Chapter; book: Book }> {
  const result: Array<{ chapter: Chapter; book: Book }> = [];
  for (const book of data.books) {
    if (book.deletedAt !== null) continue;
    if (bookFilter !== "all" && book.id !== bookFilter) continue;
    if (tagFilter && !book.tags.some((tag) => tag.toLowerCase() === tagFilter.toLowerCase())) continue;
    for (const chapter of orderedChapters(data, book)) result.push({ chapter, book });
  }
  return result;
}

export function SearchScreen() {
  const { data, replaceAll, undoReplace, openChapter } = useStore();
  const route = useRoute();
  const reduced = useReducedMotion();
  const play = useEntranceGate(
    { key: "search", maxIndex: 2, duration: 220, stagger: 12, tail: 50 },
    reduced,
  );
  const initialQuery = route.name === "search" ? route.query ?? "" : "";
  const [query, setQuery] = useState(initialQuery);
  const [debounced, setDebounced] = useState(initialQuery);
  const [replaceWith, setReplaceWith] = useState("");
  const [caseSensitive, setCaseSensitive] = useState(false);
  const [useRegex, setUseRegex] = useState(false);
  const [bookFilter, setBookFilter] = useState<string>("all");
  const [tagFilter, setTagFilter] = useState<string | null>(null);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(query), 280);
    return () => window.clearTimeout(timer);
  }, [query]);

  const gateKey = `${debounced}|${tagFilter ?? ""}|${bookFilter}|${caseSensitive ? 1 : 0}|${useRegex ? 1 : 0}`;
  const playResults = useEntranceGate(
    { key: gateKey, maxIndex: 4, duration: 200, stagger: 14, tail: 50 },
    reduced,
  );

  const activeBooks = useMemo(() => data.books.filter((book) => book.deletedAt === null), [data.books]);

  const allTags = useMemo(() => {
    const set = new Set<string>();
    for (const book of activeBooks) for (const tag of book.tags) set.add(tag);
    return [...set].sort((a, b) => a.localeCompare(b, "id"));
  }, [activeBooks]);

  const compiled = useMemo(
    () => compile(debounced, useRegex, caseSensitive),
    [debounced, useRegex, caseSensitive],
  );

  const scope = useMemo(
    () => chaptersInScope(data, bookFilter, tagFilter),
    [data, bookFilter, tagFilter],
  );

  const hits = useMemo<Hit[]>(() => {
    if (!compiled.regex || compiled.error) return [];
    const result: Hit[] = [];
    for (const { chapter, book } of scope) {
      const found = firstMatch(compiled.regex, chapter.body);
      if (!found) continue;
      const count = countMatches(compiled.regex, chapter.body);
      if (count === 0) continue;
      result.push({ chapter, book, count, firstIndex: found.index, matchLength: found.length });
    }
    result.sort((a, b) => b.count - a.count || b.chapter.updatedAt - a.chapter.updatedAt);
    return result.slice(0, 200);
  }, [compiled, scope]);

  const totalMatches = useMemo(
    () => hits.reduce((sum, hit) => sum + hit.count, 0),
    [hits],
  );

  const tagBooks = useMemo(() => {
    if (!tagFilter) return [];
    return activeBooks.filter((book) => book.tags.some((tag) => tag.toLowerCase() === tagFilter.toLowerCase()));
  }, [activeBooks, tagFilter]);

  const queryActive = debounced.trim().length > 0;
  const tagOnly = !queryActive && tagFilter !== null;
  const noFilterPrompt = !queryActive && tagFilter === null;

  const buildReplacements = () => {
    if (!compiled.regex || compiled.error) return [];
    const regex = compiled.regex;
    const replacements: Array<{ chapterId: string; body: string; spans: StyleSpan[]; count: number }> = [];
    for (const { chapter } of scope) {
      const scan = new RegExp(regex.source, regex.flags.includes("g") ? regex.flags : `${regex.flags}g`);
      const edits: Array<{ oldStart: number; oldEnd: number; newStart: number; newEnd: number }> = [];
      let newBody = "";
      let last = 0;
      let count = 0;
      for (;;) {
        const match = scan.exec(chapter.body);
        if (!match) break;
        if (match[0].length === 0) {
          scan.lastIndex += 1;
          continue;
        }
        newBody += chapter.body.slice(last, match.index);
        const newStart = newBody.length;
        newBody += replaceWith;
        edits.push({
          oldStart: match.index,
          oldEnd: match.index + match[0].length,
          newStart,
          newEnd: newBody.length,
        });
        last = match.index + match[0].length;
        count += 1;
      }
      if (count === 0) continue;
      newBody += chapter.body.slice(last);
      replacements.push({
        chapterId: chapter.id,
        body: newBody,
        spans: spansAfterReplace(chapter.body, newBody, chapter.spans, edits),
        count,
      });
    }
    return replacements;
  };

  const confirmReplace = () => {
    const replacements = buildReplacements();
    const replaced = replaceAll(replacements);
    if (replaced === 0) {
      toast("Tidak ada kecocokan untuk diganti.");
      return;
    }
    showSnackbar({
      message: `${formatNumber(replaced)} kecocokan diganti.`,
      actionLabel: "Urungkan",
      onAction: () => {
        if (undoReplace()) toast(`${replacements.length} naskah dikembalikan.`, "success");
      },
    });
  };

  const openHit = (chapter: Chapter) => {
    openChapter(chapter.id);
    navigate(`tulis/${chapter.id}`);
  };

  const filterNote =
    bookFilter !== "all"
      ? ` di buku “${activeBooks.find((book) => book.id === bookFilter)?.title ?? ""}”`
      : tagFilter
        ? ` di buku berlabel “${tagFilter}”`
        : " di seluruh pustaka";

  return (
    <div className="page page--medium">
      <TopBar title="Cari & ganti" subtitle="Lintas buku" onBack={() => navigate("pustaka")} />

      <div className="page-body stack">
        <section
          className="card card--pad search-card enter"
          style={entranceStyle(play, {
            index: 0,
            from: "TOP",
            distance: 12,
            duration: 220,
            easing: EASE_OUT,
            maxIndex: 2,
            stagger: 12,
          })}
        >
          <label className="field">
            <span className="field-label">Kata atau pola</span>
            <span className="search-input-wrap">
              <SearchIcon size={17} className="search-input-icon" />
              <input
                ref={inputRef}
                className="input search-input"
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                placeholder="Cari di semua naskah"
                autoFocus
              />
              {query ? (
                <button
                  type="button"
                  className="icon-btn icon-btn--sm search-clear"
                  onClick={() => {
                    setQuery("");
                    inputRef.current?.focus();
                  }}
                  aria-label="Bersihkan pencarian"
                >
                  <X size={15} />
                </button>
              ) : null}
            </span>
          </label>

          <div
            className="chips-row enter"
            style={entranceStyle(play, {
              index: 1,
              from: "START",
              distance: 8,
              duration: 200,
              easing: EASE_STANDARD,
              maxIndex: 2,
              stagger: 12,
            })}
          >
            <button
              type="button"
              className={`chip${caseSensitive ? " chip--selected" : ""}`}
              onClick={() => setCaseSensitive((value) => !value)}
              aria-pressed={caseSensitive}
              title="Bedakan huruf besar-kecil"
            >
              Aa
            </button>
            <button
              type="button"
              className={`chip${useRegex ? " chip--selected" : ""}`}
              onClick={() => setUseRegex((value) => !value)}
              aria-pressed={useRegex}
              title="Pakai ekspresi reguler"
            >
              .* regex
            </button>
            <button
              type="button"
              className={`chip${bookFilter === "all" ? " chip--selected" : ""}`}
              onClick={() => setBookFilter("all")}
              aria-pressed={bookFilter === "all"}
            >
              Semua buku
            </button>
            {activeBooks.map((book) => (
              <button
                key={book.id}
                type="button"
                className={`chip${bookFilter === book.id ? " chip--selected" : ""}`}
                onClick={() => setBookFilter(book.id)}
                aria-pressed={bookFilter === book.id}
              >
                {book.title}
              </button>
            ))}
          </div>
        </section>

        {allTags.length > 0 ? (
          <div
            className="tag-filter enter"
            style={entranceStyle(play, {
              index: 2,
              from: "END",
              distance: 8,
              duration: 180,
              easing: EASE_SOFT,
              maxIndex: 2,
              stagger: 12,
            })}
          >
            <span className="filter-label">Filter tag</span>
            <div className="chips-row">
              <button
                type="button"
                className={`chip chip--sm${tagFilter === null ? " chip--selected" : ""}`}
                onClick={() => setTagFilter(null)}
              >
                Semua tag
              </button>
              {allTags.map((tag) => (
                <button
                  key={tag}
                  type="button"
                  className={`chip chip--sm${tagFilter === tag ? " chip--selected" : ""}`}
                  onClick={() => setTagFilter(tagFilter === tag ? null : tag)}
                >
                  {tag}
                </button>
              ))}
            </div>
          </div>
        ) : null}

        {compiled.error && queryActive ? (
          <p className="error-card" role="alert">
            {compiled.error}
          </p>
        ) : null}

        {noFilterPrompt ? (
          <div
            className="enter"
            style={entranceStyle(play, {
              index: 2,
              from: "BOTTOM",
              distance: 10,
              duration: 200,
              easing: EASE_SOFT,
              maxIndex: 2,
              stagger: 12,
            })}
          >
            <EmptyState
              icon={<SearchIcon size={26} />}
              title="Cari di seluruh pustaka"
              text="Ketik kata untuk menemukan naskah. Nyalakan regex atau bedakan huruf besar-kecil bila perlu."
            />
          </div>
        ) : null}

        {tagOnly ? (
          <div className="stack">
            <p
              className="summary-text enter"
              style={entranceStyle(playResults, {
                index: 0,
                from: "TOP",
                distance: 8,
                duration: 180,
                easing: EASE_STANDARD,
                maxIndex: 4,
                stagger: 14,
              })}
            >
              {tagBooks.length} buku berlabel “{tagFilter}”. Ketuk kata kunci untuk mencari di dalamnya.
            </p>
            {tagBooks.length === 0 ? (
              <EmptyState
                icon={<BookOpen size={26} />}
                title="Tidak ada buku dengan tag ini"
                text="Tambahkan tag itu ke sebuah buku lewat menu Ubah buku."
              />
            ) : (
              <div className="book-grid">
                {tagBooks.map((book, index) => {
                  const chapters = orderedChapters(data, book);
                  return (
                    <button
                      key={book.id}
                      type="button"
                      className="card book-row book-row--button enter"
                      onClick={() => navigate(`buku/${book.id}`)}
                      style={entranceStyle(playResults, {
                        index: Math.min(index + 2, 4),
                        from: "BOTTOM",
                        distance: 10,
                        duration: 200,
                        easing: EASE_SOFT,
                        maxIndex: 4,
                        stagger: 14,
                      })}
                    >
                      <BookCover title={book.title} cover={book.cover} coverImage={book.coverImage} size="md" />
                      <span className="book-info">
                        <span className="book-title">{book.title}</span>
                        <span className="book-meta">
                          {chapters.length} bab · {formatNumber(chapters.reduce((sum, chapter) => sum + countWords(chapter.body), 0))} kata
                        </span>
                        <span className="book-date">Tersunting {relative(book.updatedAt)}</span>
                      </span>
                    </button>
                  );
                })}
              </div>
            )}
          </div>
        ) : null}

        {queryActive && !compiled.error ? (
          <>
            <div
              className="summary-row enter"
              style={entranceStyle(playResults, {
                index: 0,
                from: "TOP",
                distance: 8,
                duration: 180,
                easing: EASE_STANDARD,
                maxIndex: 4,
                stagger: 14,
              })}
            >
              <p className="summary-text">
                {formatNumber(totalMatches)} kecocokan di {hits.length} naskah
              </p>
            </div>

            <section className="card card--pad replace-card">
              <label className="field">
                <span className="field-label">Ganti dengan</span>
                <div className="replace-row">
                  <input
                    className="input"
                    value={replaceWith}
                    onChange={(event) => setReplaceWith(event.target.value)}
                    placeholder="Boleh kosong"
                  />
                  <button
                    type="button"
                    className="btn btn-danger"
                    disabled={totalMatches === 0}
                    onClick={() => setConfirmOpen(true)}
                  >
                    Ganti semua
                  </button>
                </div>
              </label>
            </section>

            {hits.length === 0 ? (
              <EmptyState
                icon={<SearchIcon size={26} />}
                title="Tidak ada kecocokan"
                text="Coba kata lain, matikan regex, atau ubah filter buku dan tag."
              />
            ) : (
              <div className="result-list">
                {hits.map((hit, index) => (
                  <button
                    key={hit.chapter.id}
                    type="button"
                    className="card result-card enter"
                    onClick={() => openHit(hit.chapter)}
                    style={entranceStyle(playResults, {
                      index: Math.min(index + 1, 4),
                      from: "BOTTOM",
                      distance: 10,
                      duration: 200,
                      easing: EASE_SOFT,
                      maxIndex: 4,
                      stagger: 14,
                    })}
                  >
                    <span className="result-head">
                      <span className="result-title">{hit.chapter.title}</span>
                      <span className="result-count">{hit.count}</span>
                    </span>
                    <span className="result-meta">
                      {hit.book.title} · {relative(hit.chapter.updatedAt)}
                    </span>
                    <span className="result-snippet">
                      {compiled.regex
                        ? highlightedSnippet(hit.chapter.body, { index: hit.firstIndex, length: hit.matchLength }, compiled.regex)
                        : snippet(hit.chapter.body, 140)}
                    </span>
                  </button>
                ))}
              </div>
            )}
          </>
        ) : null}
      </div>

      <ConfirmDialog
        open={confirmOpen}
        title={`Ganti ${formatNumber(totalMatches)} kecocokan?`}
        message={`“${debounced}” akan diganti dengan “${replaceWith}”${filterNote}. Naskah yang berubah disimpan dulu di Riwayat sebagai “sebelum ganti”.`}
        confirmLabel="Ganti semua"
        onClose={() => setConfirmOpen(false)}
        onConfirm={confirmReplace}
      />
    </div>
  );
}
