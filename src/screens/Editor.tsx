import { useEffect, useMemo, useRef, useState } from "react";
import {
  Check,
  Download,
  Focus,
  History,
  MoreVertical,
  Share2,
  Trash2,
  Type,
  X,
} from "lucide-react";
import type { ExportDocument } from "../lib/canvas";
import {
  editorFontChoices,
  editorFontPatch,
  selectedEditorFontId,
  type EditorFontChoice,
} from "../lib/editorFont";
import { documentForChapter } from "../lib/export";
import { customFonts, loadExportFontCss } from "../lib/fonts";
import {
  EASE_OUT,
  EASE_SOFT,
  EASE_STANDARD,
  editorWrapClassName,
  entranceStyle,
  useReducedMotion,
} from "../lib/motion";
import { back, navigate } from "../lib/router";
import { useStore } from "../lib/store";
import { countWords, formatNumber, readingMinutes } from "../lib/text";
import { showSnackbar, toast } from "../lib/toast";
import { ConfirmDialog, Modal } from "../components/Modal";
import { Menu, MenuItem, MenuLabel, MenuSeparator } from "../components/Menu";
import { ExportSheet } from "../components/ExportSheet";
import { RichEditor } from "../components/RichEditor";
import { IconAction, TopBar } from "../components/TopBar";
import { EmptyState } from "../components/EmptyState";
import { BookOpen } from "lucide-react";

export function EditorScreen({ chapterId }: { chapterId: string }) {
  const store = useStore();
  const {
    data,
    saveStatus,
    openChapter,
    updateChapterBody,
    updateChapterTitle,
    snapshotIfChanged,
    deleteChapter,
    restoreChapter,
    addPhrase,
    removePhrase,
    updateSettings,
  } = store;
  const reduced = useReducedMotion();
  const chapter = data.chapters.find((item) => item.id === chapterId);
  const book = chapter ? data.books.find((item) => item.id === chapter.bookId && item.deletedAt === null) : undefined;
  const settings = data.settings;

  const [preview, setPreview] = useState(false);
  const [focusMode, setFocusMode] = useState(false);
  const [phrasesOpen, setPhrasesOpen] = useState(false);
  const [trashOpen, setTrashOpen] = useState(false);
  const [exportDoc, setExportDoc] = useState<ExportDocument | null>(null);
  const [fontOpen, setFontOpen] = useState(false);
  const [fontChoices, setFontChoices] = useState<EditorFontChoice[]>(() => editorFontChoices([]));
  const [titleValue, setTitleValue] = useState(chapter?.title ?? "");
  const [newPhrase, setNewPhrase] = useState("");
  const [editorFont, setEditorFont] = useState("var(--font-serif)");
  const titleRef = useRef(chapter?.title ?? "");

  useEffect(() => {
    if (!chapter) return;
    openChapter(chapter.id);
    setTitleValue(chapter.title);
    titleRef.current = chapter.title;
    setPreview(false);
    setFocusMode(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [chapterId]);

  useEffect(() => {
    if (!chapter) return;
    const timer = window.setInterval(() => snapshotIfChanged(chapter.id, "auto"), 120_000);
    return () => window.clearInterval(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [chapterId]);

  useEffect(() => {
    const root = document.documentElement;
    root.dataset.focus = focusMode ? "on" : "off";
    return () => {
      root.dataset.focus = "off";
    };
  }, [focusMode]);

  useEffect(() => {
    let alive = true;
    customFonts()
      .then((list) => {
        if (alive) setFontChoices(editorFontChoices(list));
      })
      .catch(() => {
        if (alive) setFontChoices(editorFontChoices([]));
      });
    return () => {
      alive = false;
    };
  }, [fontOpen]);

  useEffect(() => {
    let alive = true;
    const key = settings.editorFontKey;
    if (!key) {
      setEditorFont(
        settings.font === "serif" ? "var(--font-serif)" : settings.font === "sans" ? "var(--font-sans)" : "var(--font-mono)",
      );
      return;
    }
    loadExportFontCss(key)
      .then((family) => {
        if (alive) setEditorFont(family === "serif" ? "var(--font-serif)" : family);
      })
      .catch(() => {
        if (alive) setEditorFont("var(--font-serif)");
      });
    return () => {
      alive = false;
    };
  }, [settings.editorFontKey, settings.font]);

  // Simpan judul dengan jeda singkat supaya tidak menulis ulang setiap ketukan.
  useEffect(() => {
    if (!chapter) return;
    const value = titleValue;
    if (value === titleRef.current) return;
    const timer = window.setTimeout(() => {
      const next = value.trim() || "Bab tanpa judul";
      titleRef.current = next;
      updateChapterTitle(chapter.id, next);
    }, 500);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [titleValue]);

  const words = useMemo(() => (chapter ? countWords(chapter.body) : 0), [chapter]);

  if (!chapter || !book || chapter.deletedAt !== null) {
    return (
      <div className="page">
        <TopBar title="Naskah" onBack={() => navigate("pustaka")} />
        <div className="page-body">
          <EmptyState
            icon={<BookOpen size={26} />}
            title="Naskah tidak ditemukan"
            text="Naskah ini mungkin sudah dipindahkan ke Sampah atau dihapus."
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

  const selectedFontId = selectedEditorFontId(settings);
  const chooseEditorFont = (choice: EditorFontChoice) => {
    updateSettings(editorFontPatch(choice));
    setFontOpen(false);
  };

  const commitTitle = () => {
    const next = titleValue.trim() || "Bab tanpa judul";
    if (next !== chapter.title) updateChapterTitle(chapter.id, next);
    titleRef.current = next;
    if (next !== titleValue) setTitleValue(next);
  };

  const shareText = async () => {
    const text = chapter.body.trim();
    if (!text) {
      toast("Naskah masih kosong.");
      return;
    }
    const shareData = { title: chapter.title, text: `${chapter.title}\n\n${text}` };
    try {
      if (navigator.share) {
        await navigator.share(shareData);
        return;
      }
      await navigator.clipboard.writeText(shareData.text);
      toast("Teks disalin ke papan klip.", "success");
    } catch {
      toast("Teks tidak bisa dibagikan di peramban ini.", "danger");
    }
  };

  const addNewPhrase = () => {
    const value = newPhrase.trim();
    if (!value) return;
    if (addPhrase(value)) {
      setNewPhrase("");
      toast("Frasa ditambahkan.", "success");
    } else {
      toast("Frasa sudah ada atau sudah mencapai batas 20.", "info");
    }
  };

  const onTrash = () => {
    const chapterToTrash = { id: chapter.id, title: chapter.title };
    deleteChapter(chapterToTrash.id);
    navigate("pustaka");
    showSnackbar({
      message: `Bab “${chapterToTrash.title}” dipindahkan ke sampah.`,
      actionLabel: "Urungkan",
      onAction: () => {
        restoreChapter(chapterToTrash.id);
        toast("Bab dikembalikan.");
      },
    });
  };

  const enterStyle = (spec: Parameters<typeof entranceStyle>[1]) =>
    reduced ? undefined : entranceStyle(true, spec);

  return (
    <div className={`editor-page${focusMode ? " editor-page--focus" : ""}`}>
      {!focusMode ? (
        <div className="editor-top">
          <TopBar
            title={book.title}
            subtitle={chapter.title}
            onBack={() => back(`buku/${book.id}`)}
            actions={
              <>
                <IconAction label="Riwayat versi" onClick={() => navigate(`riwayat/${chapter.id}`)}>
                  <History size={19} />
                </IconAction>
                <IconAction label="Ekspor" onClick={() => setExportDoc(documentForChapter(data, book, chapter))}>
                  <Download size={19} />
                </IconAction>
                <Menu label="Menu naskah" trigger={<MoreVertical size={19} />}>
                  {(close) => (
                    <>
                      <MenuLabel>{chapter.title}</MenuLabel>
                      <MenuItem
                        icon={<History size={15} />}
                        onClick={() => {
                          close();
                          navigate(`riwayat/${chapter.id}`);
                        }}
                      >
                        Riwayat versi
                      </MenuItem>
                      <MenuItem
                        onClick={() => {
                          close();
                          setPreview((value) => !value);
                        }}
                      >
                        {preview ? "Kembali menulis" : "Pratinjau"}
                      </MenuItem>
                      <MenuItem
                        icon={<Focus size={15} />}
                        onClick={() => {
                          close();
                          setFocusMode((value) => !value);
                        }}
                      >
                        {focusMode ? "Keluar mode fokus" : "Mode fokus"}
                      </MenuItem>
                      <MenuItem
                        icon={<Type size={15} />}
                        onClick={() => {
                          close();
                          setFontOpen(true);
                        }}
                      >
                        Ganti font
                      </MenuItem>
                      <MenuItem
                        icon={<Share2 size={15} />}
                        onClick={() => {
                          close();
                          void shareText();
                        }}
                      >
                        Bagikan teks
                      </MenuItem>
                      <MenuItem
                        icon={<Download size={15} />}
                        onClick={() => {
                          close();
                          setExportDoc(documentForChapter(data, book, chapter));
                        }}
                      >
                        Ekspor…
                      </MenuItem>
                      <MenuSeparator />
                      <MenuItem
                        danger
                        icon={<Trash2 size={15} />}
                        onClick={() => {
                          close();
                          setTrashOpen(true);
                        }}
                      >
                        Pindahkan ke sampah
                      </MenuItem>
                    </>
                  )}
                </Menu>
              </>
            }
          />
        </div>
      ) : (
        <button
          type="button"
          className="focus-exit btn btn-secondary btn-sm"
          onClick={() => setFocusMode(false)}
        >
          Keluar mode fokus
        </button>
      )}

      <div
        className={editorWrapClassName(preview, reduced)}
        style={enterStyle({
          index: 0,
          from: "START",
          distance: 8,
          duration: 200,
          easing: EASE_STANDARD,
          maxIndex: 2,
          stagger: 12,
        })}
      >
        {!focusMode ? (
          <>
            <input
              className="editor-title-input"
              value={titleValue}
              onChange={(event) => setTitleValue(event.target.value)}
              onBlur={commitTitle}
              onKeyDown={(event) => {
                if (event.key === "Enter") {
                  event.preventDefault();
                  commitTitle();
                  const textarea = document.querySelector<HTMLTextAreaElement>(".editor-textarea");
                  textarea?.focus();
                }
              }}
              placeholder="Tanpa judul"
              aria-label="Judul bab"
              style={enterStyle({
                index: 0,
                from: "TOP",
                distance: 10,
                duration: 200,
                easing: EASE_STANDARD,
                maxIndex: 2,
                stagger: 12,
              })}
            />
            <div
              className="editor-meta-row"
              style={enterStyle({
                index: 1,
                from: "TOP",
                distance: 8,
                duration: 200,
                easing: EASE_SOFT,
                maxIndex: 2,
                stagger: 12,
              })}
            >
              <span className="editor-meta">
                {formatNumber(words)} kata · sekitar {readingMinutes(words)} menit baca
              </span>
              <span className={`editor-status${saveStatus === "saving" ? " editor-status--saving" : ""}`}>
                {saveStatus === "saving" ? "Menyimpan…" : "Tersimpan"}
              </span>
            </div>
          </>
        ) : null}

        <RichEditor
          chapterId={chapter.id}
          body={chapter.body}
          spans={chapter.spans}
          settings={settings}
          fontFamily={editorFont}
          onChange={(body, spans) => updateChapterBody(chapter.id, body, spans)}
          onManagePhrases={() => setPhrasesOpen(true)}
          focusMode={focusMode}
          preview={preview}
          onTogglePreview={() => setPreview((value) => !value)}
        />
      </div>

      <Modal
        open={phrasesOpen}
        onClose={() => setPhrasesOpen(false)}
        title="Frasa cepat"
        description="Frasa muncul di bilah Sisipkan saat menulis dan bisa dipakai ulang."
        footer={
          <button type="button" className="btn btn-primary" onClick={() => setPhrasesOpen(false)}>
            Selesai
          </button>
        }
      >
        <div className="phrase-manage">
          {settings.phrases.length === 0 ? (
            <p className="hint">Belum ada frasa. Tambahkan satu di bawah.</p>
          ) : (
            <div className="phrase-manage-list">
              {settings.phrases.map((phrase) => (
                <span key={phrase} className="phrase-manage-item">
                  <span>{phrase}</span>
                  <button
                    type="button"
                    className="icon-btn icon-btn--sm"
                    onClick={() => removePhrase(phrase)}
                    aria-label={`Hapus frasa ${phrase}`}
                  >
                    <X size={14} />
                  </button>
                </span>
              ))}
            </div>
          )}
          <div className="phrase-add-row">
            <input
              className="input"
              value={newPhrase}
              onChange={(event) => setNewPhrase(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === "Enter") {
                  event.preventDefault();
                  addNewPhrase();
                }
              }}
              placeholder="Frasa baru"
              maxLength={80}
            />
            <button type="button" className="btn btn-secondary" onClick={addNewPhrase} disabled={!newPhrase.trim()}>
              Tambah
            </button>
          </div>
          <p className="hint">Maksimal 20 frasa. Perubahan langsung tersimpan di Setelan.</p>
        </div>
      </Modal>

      <ConfirmDialog
        open={trashOpen}
        title="Pindahkan ke sampah?"
        message={`Naskah “${chapter.title}” bisa dipulihkan dari Sampah di Setelan.`}
        confirmLabel="Pindahkan"
        onClose={() => setTrashOpen(false)}
        onConfirm={onTrash}
      />

      <Modal
        open={fontOpen}
        onClose={() => setFontOpen(false)}
        title="Ganti font"
        description="Huruf untuk menulis di editor. Huruf ekspor tidak berubah."
        footer={
          <button type="button" className="btn btn-primary" onClick={() => setFontOpen(false)}>
            Selesai
          </button>
        }
      >
        <div className="editor-font-choices">
          {fontChoices.map((choice) => {
            const selected = choice.id === selectedFontId;
            return (
              <button
                key={choice.id}
                type="button"
                className={`option-row${selected ? " option-row--selected" : ""}`}
                onClick={() => chooseEditorFont(choice)}
                aria-pressed={selected}
              >
                <span>{choice.label}</span>
                {selected ? <Check size={16} /> : null}
              </button>
            );
          })}
        </div>
        <p className="hint">
          Impor font sendiri kapan saja lewat Setelan → Huruf ekspor. Pilihan ini hanya berlaku untuk editor.
        </p>
      </Modal>

      <ExportSheet open={exportDoc !== null} doc={exportDoc} onClose={() => setExportDoc(null)} />
    </div>
  );
}

export { EASE_OUT, back };
