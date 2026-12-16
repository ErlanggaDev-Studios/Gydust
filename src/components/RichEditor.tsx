/**
 * Penyunting teks kaya: textarea transparan di atas lapisan teks bergaya
 * dengan metrik huruf yang sama persis, supaya kursor, pilihan, dan spasi
 * tetap selaras. Gaya tebal/miring disimulasikan tanpa mengubah lebar huruf.
 */

import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import type { CSSProperties } from "react";
import type { RichStyle, Settings, StyleSpan } from "../lib/types";
import {
  activeLineStyle,
  inlineStylesAt,
  isInlineStyle,
  lineStyleOf,
  linesOf,
  spansAfterEdit,
  toggleInlineStyle,
  toggleLineStyle,
  type TextLine,
} from "../lib/richtext";
import { countWords, formatDateLong } from "../lib/text";

interface RichEditorProps {
  chapterId: string;
  body: string;
  spans: StyleSpan[];
  settings: Settings;
  fontFamily: string;
  onChange: (body: string, spans: StyleSpan[]) => void;
  onManagePhrases: () => void;
  focusMode: boolean;
  preview: boolean;
  onTogglePreview: () => void;
}

const SYMBOLS: Array<{ label: string; text: string; title: string }> = [
  { label: "“", text: "“", title: "Tanda kutip buka" },
  { label: "”", text: "”", title: "Tanda kutip tutup" },
  { label: "—", text: "—", title: "Tanda pisah" },
  { label: "…", text: "…", title: "Elipsis" },
];

function sameSpans(a: StyleSpan[], b: StyleSpan[]): boolean {
  return a.length === b.length && a.every((s, i) => s.start === b[i].start && s.end === b[i].end && s.style === b[i].style);
}

function hasStyle(spans: StyleSpan[], style: RichStyle, offset: number): boolean {
  return spans.some((span) => span.style === style && span.start <= offset && offset < span.end);
}

interface RenderRun {
  text: string;
  bold: boolean;
  italic: boolean;
  code: boolean;
}

function lineRuns(text: string, spans: StyleSpan[], line: TextLine): RenderRun[] {
  const points = new Set<number>([line.start, line.end]);
  for (const span of spans) {
    if (!isInlineStyle(span.style)) continue;
    if (span.end <= line.start || span.start >= line.end) continue;
    points.add(Math.max(line.start, span.start));
    points.add(Math.min(line.end, span.end));
  }
  const sorted = [...points].sort((a, b) => a - b);
  const runs: RenderRun[] = [];
  for (let i = 0; i < sorted.length - 1; i += 1) {
    const start = sorted[i];
    const end = sorted[i + 1];
    if (end <= start) continue;
    const slice = text.slice(start, end);
    const bold = hasStyle(spans, "BOLD", start);
    const italic = hasStyle(spans, "ITALIC", start);
    const code = hasStyle(spans, "CODE", start);
    const last = runs[runs.length - 1];
    if (last && last.bold === bold && last.italic === italic && last.code === code) last.text += slice;
    else runs.push({ text: slice, bold, italic, code });
  }
  return runs;
}

export function RichEditor({
  chapterId,
  body,
  spans,
  settings,
  fontFamily,
  onChange,
  onManagePhrases,
  focusMode,
  preview,
  onTogglePreview,
}: RichEditorProps) {
  const [text, setText] = useState(body);
  const [localSpans, setLocalSpans] = useState(spans);
  const [selection, setSelection] = useState<[number, number]>([body.length, body.length]);
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const overlayRef = useRef<HTMLDivElement>(null);
  const frameRef = useRef<HTMLDivElement>(null);
  const selectionRef = useRef<[number, number]>([body.length, body.length]);
  const textRef = useRef(body);
  const spansRef = useRef(spans);

  // Muat ulang hanya saat berpindah bab; ketikan memakai state lokal.
  useEffect(() => {
    setText(body);
    setLocalSpans(spans);
    const caret: [number, number] = [body.length, body.length];
    setSelection(caret);
    selectionRef.current = caret;
    textRef.current = body;
    spansRef.current = spans;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [chapterId]);

  const resize = () => {
    const textarea = textareaRef.current;
    if (!textarea) return;
    textarea.style.height = "auto";
    textarea.style.height = `${Math.max(textarea.scrollHeight, 240)}px`;
  };

  useLayoutEffect(() => {
    resize();
  }, [text, settings.fontSize, settings.lineHeight, settings.font, fontFamily, preview]);

  useEffect(() => {
    const onResize = () => resize();
    window.addEventListener("resize", onResize);
    return () => window.removeEventListener("resize", onResize);
  }, []);

  const lineStyle = useMemo(
    () => (selection[0] === selection[1] ? activeLineStyle(localSpans, text, selection) : null),
    [localSpans, text, selection],
  );
  const inlineActive = useMemo(() => inlineStylesAt(localSpans, selection), [localSpans, selection]);

  const emit = (nextText: string, nextSpans: StyleSpan[]) => {
    textRef.current = nextText;
    spansRef.current = nextSpans;
    onChange(nextText, nextSpans);
  };

  const readSelection = (): [number, number] => {
    const textarea = textareaRef.current;
    if (!textarea) return selectionRef.current;
    const next: [number, number] = [textarea.selectionStart, textarea.selectionEnd];
    selectionRef.current = next;
    setSelection(next);
    return next;
  };

  const focusWith = (range: [number, number]) => {
    window.requestAnimationFrame(() => {
      const textarea = textareaRef.current;
      if (!textarea) return;
      textarea.focus();
      textarea.setSelectionRange(range[0], range[1]);
      selectionRef.current = range;
      setSelection(range);
    });
  };

  const toggleStyle = (style: RichStyle) => {
    const textarea = textareaRef.current;
    if (!textarea) return;
    const sel: [number, number] = [textarea.selectionStart, textarea.selectionEnd];
    const currentSpans = spansRef.current;
    const nextSpans = isInlineStyle(style)
      ? toggleInlineStyle(currentSpans, textRef.current, sel, style)
      : toggleLineStyle(currentSpans, textRef.current, sel, style);
    setLocalSpans(nextSpans);
    spansRef.current = nextSpans;
    setSelection(sel);
    selectionRef.current = sel;
    emit(textRef.current, nextSpans);
    textarea.focus();
  };

  const insertText = (snippet: string) => {
    const textarea = textareaRef.current;
    if (!textarea) return;
    const current = textRef.current;
    const start = textarea.selectionStart;
    const end = textarea.selectionEnd;
    const nextText = current.slice(0, start) + snippet + current.slice(end);
    const styles = inlineStylesAt(spansRef.current, [start, start]);
    const nextSpans = spansAfterEdit(current, nextText, spansRef.current, styles);
    setText(nextText);
    setLocalSpans(nextSpans);
    emit(nextText, nextSpans);
    const caret: [number, number] = [start + snippet.length, start + snippet.length];
    focusWith(caret);
    resize();
  };

  const onTextareaChange = (event: React.ChangeEvent<HTMLTextAreaElement>) => {
    const nextText = event.target.value;
    const current = textRef.current;
    const prevSelection = selectionRef.current;
    const styles = inlineStylesAt(spansRef.current, prevSelection);
    const nextSpans = spansAfterEdit(current, nextText, spansRef.current, styles);
    setText(nextText);
    setLocalSpans(nextSpans);
    emit(nextText, nextSpans);
    const next: [number, number] = [event.target.selectionStart, event.target.selectionEnd];
    selectionRef.current = next;
    setSelection(next);
  };

  const handleScroll = () => {
    const textarea = textareaRef.current;
    const overlay = overlayRef.current;
    if (!textarea || !overlay) return;
    overlay.scrollTop = textarea.scrollTop;
    overlay.scrollLeft = textarea.scrollLeft;
  };

  const styleVars = {
    "--editor-size": `${settings.fontSize}px`,
    "--editor-leading": String(settings.lineHeight),
    "--editor-line": `${Math.round(settings.fontSize * settings.lineHeight * 100) / 100}px`,
    "--editor-font": fontFamily,
    "--editor-para": `${Math.round(settings.paragraphSpacing * 22)}px`,
    "--page-width": `${settings.widthDp}px`,
  } as CSSProperties;

  const lines = useMemo(() => linesOf(text), [text]);

  const formatActive = (style: RichStyle): boolean => {
    if (isInlineStyle(style)) return inlineActive.has(style);
    return lineStyle === style;
  };

  return (
    <div className={`editor-area${focusMode ? " editor-area--focus" : ""}`} style={styleVars}>
      {!preview ? (
        <>
          <div className="editor-frame" ref={frameRef}>
            <div
              className={`editor-overlay${settings.rulings ? " editor-rulings" : ""}`}
              ref={overlayRef}
              aria-hidden="true"
            >
              {lines.map((line, index) => {
                const block = lineStyleOf(localSpans, line);
                const runs = lineRuns(text, localSpans, line);
                const classes = ["rt-line"];
                if (block === "HEADING") classes.push("rt-line--heading");
                if (block === "BULLET") classes.push("rt-line--bullet");
                if (block === "QUOTE") classes.push("rt-line--quote");
                return (
                  <div key={`${line.start}-${index}`} className={classes.join(" ")}>
                    {runs.length === 0
                      ? "\u200b"
                      : runs.map((run, runIndex) => {
                          const runClasses: string[] = [];
                          if (run.bold || block === "HEADING") runClasses.push("rt-bold");
                          if (run.italic || block === "QUOTE") runClasses.push("rt-italic");
                          if (run.code) runClasses.push("rt-code");
                          return runClasses.length > 0 ? (
                            <span key={runIndex} className={runClasses.join(" ")}>
                              {run.text}
                            </span>
                          ) : (
                            <span key={runIndex}>{run.text}</span>
                          );
                        })}
                  </div>
                );
              })}
            </div>
            <textarea
              ref={textareaRef}
              className={`editor-textarea${settings.rulings ? " editor-rulings" : ""}`}
              value={text}
              onChange={onTextareaChange}
              onSelect={readSelection}
              onKeyUp={readSelection}
              onMouseUp={readSelection}
              onTouchEnd={readSelection}
              onScroll={handleScroll}
              spellCheck
              autoCapitalize="sentences"
              placeholder="Mulai menulis…"
              aria-label="Isi naskah"
            />
          </div>

          <div className="format-bar" role="toolbar" aria-label="Format teks">
            <button
              type="button"
              className={`format-chip format-chip--bold${formatActive("BOLD") ? " format-chip--active" : ""}`}
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => toggleStyle("BOLD")}
              aria-pressed={formatActive("BOLD")}
              title="Tebal"
            >
              B
            </button>
            <button
              type="button"
              className={`format-chip format-chip--italic${formatActive("ITALIC") ? " format-chip--active" : ""}`}
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => toggleStyle("ITALIC")}
              aria-pressed={formatActive("ITALIC")}
              title="Miring"
            >
              I
            </button>
            <button
              type="button"
              className={`format-chip${formatActive("HEADING") ? " format-chip--active" : ""}`}
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => toggleStyle("HEADING")}
              aria-pressed={formatActive("HEADING")}
              title="Judul bagian"
            >
              H2
            </button>
            <button
              type="button"
              className={`format-chip${formatActive("BULLET") ? " format-chip--active" : ""}`}
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => toggleStyle("BULLET")}
              aria-pressed={formatActive("BULLET")}
              title="Daftar butir"
            >
              •
            </button>
            <button
              type="button"
              className={`format-chip${formatActive("QUOTE") ? " format-chip--active" : ""}`}
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => toggleStyle("QUOTE")}
              aria-pressed={formatActive("QUOTE")}
              title="Kutipan"
            >
              Kutip
            </button>
            {SYMBOLS.map((symbol) => (
              <button
                key={symbol.label}
                type="button"
                className="format-chip"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => insertText(symbol.text)}
                title={symbol.title}
              >
                {symbol.label}
              </button>
            ))}
            <button
              type="button"
              className="format-chip"
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => insertText(formatDateLong(Date.now()))}
              title="Sisipkan tanggal hari ini"
            >
              Tanggal
            </button>
          </div>

          {!focusMode ? (
            <div className="phrase-bar" aria-label="Frasa cepat">
              <span className="phrase-label">Sisipkan</span>
              <div className="phrase-scroll">
                {settings.phrases.map((phrase) => (
                  <button
                    key={phrase}
                    type="button"
                    className="phrase-chip"
                    onMouseDown={(event) => event.preventDefault()}
                    onClick={() => insertText(phrase)}
                  >
                    {phrase}
                  </button>
                ))}
                <button
                  type="button"
                  className="phrase-add"
                  onClick={onManagePhrases}
                  aria-label="Kelola frasa cepat"
                  title="Kelola frasa cepat"
                >
                  +
                </button>
              </div>
            </div>
          ) : null}
        </>
      ) : (
        <div className="preview-pane">
          <RichPreview body={text} spans={localSpans} paragraphSpacing={settings.paragraphSpacing} />
        </div>
      )}

      <div className="editor-bottom">
        <span className="editor-bottom-info">
          {countWords(text).toLocaleString("id-ID")} kata · {text.length.toLocaleString("id-ID")} karakter
        </span>
        <div className="editor-bottom-actions">
          <button type="button" className="btn btn-ghost btn-sm" onClick={onManagePhrases}>
            Frasa
          </button>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={onTogglePreview}
          >
            {preview ? "Tulis" : "Pratinjau"}
          </button>
        </div>
      </div>
    </div>
  );
}

interface RichPreviewProps {
  body: string;
  spans: StyleSpan[];
  paragraphSpacing?: number;
  className?: string;
}

/** Pratinjau baca dengan gaya tebal, miring, judul, butir, dan kutipan. */
export function RichPreview({ body, spans, paragraphSpacing = 0, className = "" }: RichPreviewProps) {
  const lines = linesOf(body);
  const style = { "--preview-para": `${Math.round(paragraphSpacing * 22)}px` } as CSSProperties;
  return (
    <div className={`rich-preview ${className}`.trim()} style={style}>
      {lines.map((line, index) => {
        const block = lineStyleOf(spans, line);
        const runs = lineRuns(body, spans, line);
        const isEmpty = line.start === line.end;
        const classes = ["preview-line"];
        if (isEmpty) classes.push("preview-line--blank");
        if (block === "HEADING") classes.push("preview-line--heading");
        if (block === "BULLET") classes.push("preview-line--bullet");
        if (block === "QUOTE") classes.push("preview-line--quote");
        return (
          <div key={`${line.start}-${index}`} className={classes.join(" ")}>
            {isEmpty
              ? "\u200b"
              : runs.map((run, runIndex) => {
                  const runClasses: string[] = [];
                  if (run.bold) runClasses.push("pv-bold");
                  if (run.italic) runClasses.push("pv-italic");
                  if (run.code) runClasses.push("pv-code");
                  return runClasses.length > 0 ? (
                    <span key={runIndex} className={runClasses.join(" ")}>
                      {run.text}
                    </span>
                  ) : (
                    <span key={runIndex}>{run.text}</span>
                  );
                })}
          </div>
        );
      })}
    </div>
  );
}

export { sameSpans };
