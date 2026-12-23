import { useEffect, useMemo, useRef, useState } from "react";
import { ImagePlus, Trash2 } from "lucide-react";
import type { Book } from "../lib/types";
import { COVERS } from "../lib/covers";
import { useStore } from "../lib/store";
import { Modal } from "./Modal";
import { CoverCropDialog } from "./CoverCropDialog";

interface BookDialogProps {
  open: boolean;
  book?: Book;
  onClose: () => void;
  onSaved: (id: string) => void;
}

export function parseTags(value: string): string[] {
  const seen = new Set<string>();
  const result: string[] = [];
  for (const part of value.split(",")) {
    const tag = part.trim().replace(/^#+/, "").trim();
    if (!tag) continue;
    const key = tag.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    result.push(tag.slice(0, 24));
  }
  return result.slice(0, 8);
}

function readFileAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(new Error("Berkas tidak bisa dibaca."));
    reader.readAsDataURL(file);
  });
}

/** Dialog buat/ubah buku: judul, penulis, tag, sampul warna atau gambar. */
export function BookDialog({ open, book, onClose, onSaved }: BookDialogProps) {
  const { data, createBook, updateBook, authorFor } = useStore();
  const [title, setTitle] = useState("");
  const [author, setAuthor] = useState("");
  const [tags, setTags] = useState("");
  const [cover, setCover] = useState(0);
  const [coverImage, setCoverImage] = useState("");
  const [coverSource, setCoverSource] = useState<string | undefined>(undefined);
  const [error, setError] = useState("");
  const [shake, setShake] = useState(false);
  const [cropSource, setCropSource] = useState<string | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!open) return;
    setTitle(book?.title ?? "");
    setAuthor(book?.author ?? "");
    setTags((book?.tags ?? []).join(", "));
    setCover(book?.cover ?? 0);
    setCoverImage(book?.coverImage ?? "");
    setCoverSource(book?.coverSource);
    setError("");
    setShake(false);
    setCropSource(null);
  }, [open, book]);

  const knownTags = useMemo(() => {
    const set = new Set<string>();
    for (const item of data.books) {
      if (item.deletedAt !== null) continue;
      for (const tag of item.tags) set.add(tag);
    }
    return [...set].sort((a, b) => a.localeCompare(b, "id"));
  }, [data.books]);

  const parsedTags = parseTags(tags);

  const addTag = (tag: string) => {
    const current = parseTags(tags);
    if (current.some((item) => item.toLowerCase() === tag.toLowerCase())) return;
    setTags([...current, tag].join(", "));
  };

  const submit = () => {
    if (!title.trim()) {
      setError("Judul belum diisi.");
      setShake(true);
      window.setTimeout(() => setShake(false), 320);
      return;
    }
    const input = {
      title: title.trim(),
      author: author.trim(),
      tags: parsedTags,
      cover,
      coverImage,
      coverSource,
    };
    if (book) {
      updateBook(book.id, input);
      onSaved(book.id);
    } else {
      const id = createBook(input);
      onSaved(id);
    }
    onClose();
  };

  const profile = data.settings.profile;
  const previewAuthor = author.trim() || authorFor(book ?? ({ author: "", title: title || "Tanpa judul", tags: [], cover, coverImage, volumes: [], id: "", createdAt: 0, updatedAt: 0, deletedAt: null }));

  return (
    <>
      <Modal
        open={open && cropSource === null}
        onClose={onClose}
        title={book ? "Ubah buku" : "Buku baru"}
        description="Tulis judul, penulis, dan tag. Semua bisa diubah nanti."
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={onClose}>
              Batal
            </button>
            <button type="button" className="btn btn-primary" onClick={submit}>
              Simpan
            </button>
          </>
        }
      >
        <div className={`book-form${shake ? " shake" : ""}`}>
          <label className="field">
            <span className="field-label">Judul buku</span>
            <input
              className={`input${error ? " input--error" : ""}`}
              value={title}
              onChange={(event) => {
                setTitle(event.target.value);
                if (error) setError("");
              }}
              placeholder="Misalnya: Hujan di Kota Tua"
              autoFocus
            />
            {error ? <span className="field-error">{error}</span> : null}
          </label>
          <label className="field">
            <span className="field-label">Penulis (opsional)</span>
            <input
              className="input"
              value={author}
              onChange={(event) => setAuthor(event.target.value)}
              placeholder={profile.penName.trim() ? `Ikut nama pena: ${profile.penName.trim()}` : "Nama penulis di buku ini"}
            />
          </label>
          <label className="field">
            <span className="field-label">Tag</span>
            <input
              className="input"
              value={tags}
              onChange={(event) => setTags(event.target.value)}
              placeholder="fiksi, draf, 2026"
            />
            <span className="field-hint">Pisahkan dengan koma. Tag dipakai untuk menyaring di Cari &amp; ganti.</span>
          </label>
          {knownTags.length > 0 ? (
            <div className="tag-suggestions">
              {knownTags.slice(0, 12).map((tag) => (
                <button
                  key={tag}
                  type="button"
                  className={`chip chip--sm${parsedTags.some((item) => item.toLowerCase() === tag.toLowerCase()) ? " chip--selected" : ""}`}
                  onClick={() => addTag(tag)}
                >
                  {tag}
                </button>
              ))}
            </div>
          ) : null}

          <div className="cover-editor">
            <div className="cover-editor-preview">
              <div
                className="cover cover--md"
                style={{
                  background: coverImage
                    ? COVERS[cover].top
                    : `linear-gradient(150deg, ${COVERS[cover].top}, ${COVERS[cover].bottom})`,
                  color: COVERS[cover].ink,
                }}
              >
                {coverImage ? (
                  <img src={coverImage} alt="Pratinjau sampul" className="cover-img" />
                ) : (
                  <>
                    <span className="cover-title">{title.trim() || "Tanpa judul"}</span>
                    <span className="cover-mark" style={{ background: COVERS[cover].accent }} />
                    <span className="cover-brand">{previewAuthor.trim() || "Gydust"}</span>
                  </>
                )}
              </div>
            </div>
            <div className="cover-editor-controls">
              <span className="field-label">Gambar sampul</span>
              <div className="button-row">
                <button type="button" className="btn btn-secondary btn-sm" onClick={() => fileRef.current?.click()}>
                  <ImagePlus size={15} />
                  {coverImage ? "Ganti sampul" : "Pilih dari galeri"}
                </button>
                {coverImage ? (
                  <button
                    type="button"
                    className="btn btn-ghost btn-sm"
                    onClick={() => {
                      setCoverImage("");
                      setCoverSource(undefined);
                    }}
                  >
                    <Trash2 size={15} />
                    Hapus gambar
                  </button>
                ) : null}
              </div>
              <span className="field-hint">Atau pilih warna sampul:</span>
              <div className="swatch-row">
                {COVERS.map((palette, index) => (
                  <button
                    key={palette.name}
                    type="button"
                    className={`swatch${cover === index && !coverImage ? " swatch--selected" : ""}`}
                    style={{ background: `linear-gradient(150deg, ${palette.top}, ${palette.bottom})` }}
                    onClick={() => {
                      setCover(index);
                      setCoverImage("");
                      setCoverSource(undefined);
                    }}
                    aria-label={`Warna sampul ${palette.name}`}
                    title={palette.name}
                  />
                ))}
              </div>
              <span className="field-hint">
                Gambar dipotong 3:4 dan disimpan di perangkat ini. Warna dipakai bila tidak ada gambar.
              </span>
            </div>
          </div>
        </div>
      </Modal>

      <CoverCropDialog
        open={cropSource !== null}
        source={cropSource ?? ""}
        onCancel={() => setCropSource(null)}
        onApply={(dataUrl) => {
          setCoverImage(dataUrl);
          setCoverSource(cropSource ?? undefined);
          setCropSource(null);
        }}
      />

      <input
        ref={fileRef}
        type="file"
        accept="image/*"
        hidden
        onChange={async (event) => {
          const file = event.target.files?.[0];
          event.target.value = "";
          if (!file) return;
          try {
            const dataUrl = await readFileAsDataUrl(file);
            setCropSource(dataUrl);
          } catch {
            setError("Gambar tidak bisa dibaca.");
          }
        }}
      />
    </>
  );
}

export { readFileAsDataUrl };
