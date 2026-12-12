import { useEffect, useState } from "react";
import { Crop, ImagePlus, Trash2 } from "lucide-react";
import type { Book } from "../lib/types";
import { COVERS, coverClass } from "./Cover";
import { Modal } from "./Modal";
import { CoverCropDialog } from "./CoverCropDialog";

export interface BookValues {
  title: string;
  author: string;
  tags: string[];
  color: string;
  coverImage: string;
  coverSource: string;
}

/** Lebar gambar asli yang disimpan, supaya potongan tetap bisa diatur ulang. */
const SOURCE_WIDTH = 1600;

/** Perkecil gambar menjadi JPEG data URL supaya ikut tersimpan di perangkat. */
function readCover(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const image = new Image();
    image.onload = () => {
      URL.revokeObjectURL(url);
      const scale = Math.min(1, SOURCE_WIDTH / image.width);
      const canvas = document.createElement("canvas");
      canvas.width = Math.max(1, Math.round(image.width * scale));
      canvas.height = Math.max(1, Math.round(image.height * scale));
      const context = canvas.getContext("2d");
      if (!context) {
        reject(new Error("Gambar tidak bisa dibaca."));
        return;
      }
      context.drawImage(image, 0, 0, canvas.width, canvas.height);
      resolve(canvas.toDataURL("image/jpeg", 0.88));
    };
    image.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error("Berkas ini bukan gambar yang didukung."));
    };
    image.src = url;
  });
}

interface BookDialogProps {
  open: boolean;
  book: Book | null;
  onClose: () => void;
  onSubmit: (values: BookValues) => void;
}

export function BookDialog({ open, book, onClose, onSubmit }: BookDialogProps) {
  const [title, setTitle] = useState("");
  const [author, setAuthor] = useState("");
  const [tags, setTags] = useState("");
  const [color, setColor] = useState("clay");
  const [coverImage, setCoverImage] = useState("");
  const [coverSource, setCoverSource] = useState("");
  const [cropOpen, setCropOpen] = useState(false);
  const [cropSource, setCropSource] = useState("");
  const [coverError, setCoverError] = useState("");
  const [cropError, setCropError] = useState("");

  useEffect(() => {
    if (!open) return;
    setTitle(book?.title ?? "");
    setAuthor(book?.author ?? "");
    setTags(book?.tags.join(", ") ?? "");
    setColor(book?.color ?? COVERS[0].id);
    setCoverImage(book?.coverImage ?? "");
    setCoverSource(book?.coverSource ?? "");
    setCropOpen(false);
    setCropSource("");
    setCoverError("");
  }, [open, book]);

  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    if (!title.trim()) return;
    onSubmit({
      title: title.trim(),
      author: author.trim(),
      tags: tags
        .split(",")
        .map((tag) => tag.trim())
        .filter(Boolean)
        .slice(0, 6),
      color,
      coverImage,
      coverSource,
    });
    onClose();
  };

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={book ? "Ubah buku" : "Buku baru"}
      description={book ? "Perbarui identitas buku tanpa menyentuh isinya." : "Beri nama bukunya dulu. Semua bisa diubah nanti."}
      footer={
        <>
          <button type="button" className="btn" onClick={onClose}>
            Batal
          </button>
          <button type="submit" form="book-form" className="btn btn-primary">
            {book ? "Simpan perubahan" : "Buat buku"}
          </button>
        </>
      }
    >
      <form id="book-form" className="form" onSubmit={submit}>
        <label className="field">
          <span className="label">Judul buku</span>
          <input
            className="input"
            value={title}
            onChange={(event) => setTitle(event.target.value)}
            placeholder="Misalnya: Catatan Harian"
            maxLength={80}
            autoFocus
            required
          />
        </label>
        <label className="field">
          <span className="label">Penulis</span>
          <input
            className="input"
            value={author}
            onChange={(event) => setAuthor(event.target.value)}
            placeholder="Nama pena atau namamu"
            maxLength={60}
          />
        </label>
        <label className="field">
          <span className="label">Label</span>
          <input
            className="input"
            value={tags}
            onChange={(event) => setTags(event.target.value)}
            placeholder="fiksi, jurnal, draf"
            maxLength={120}
          />
          <span className="hint">Pisahkan dengan koma. Maksimal enam label.</span>
        </label>
        <fieldset className="field">
          <legend className="label">Warna sampul</legend>
          <div className="cover-options">
            {COVERS.map((cover) => (
              <button
                key={cover.id}
                type="button"
                className={`cover-option ${coverClass(cover.id)}${color === cover.id ? " is-active" : ""}`}
                onClick={() => setColor(cover.id)}
                aria-pressed={color === cover.id}
                aria-label={`Sampul ${cover.label}`}
                title={cover.label}
              >
                <span className="cover-option-sheen" />
              </button>
            ))}
          </div>
        </fieldset>
        <div className="field">
          <span className="label">Gambar sampul</span>
          <p className="hint">
            Pilih foto, atur potongannya, lalu simpan. Gambar menutupi warna sampul saat di rak
            buku.
          </p>
          <div className="cover-image-row">
            {coverImage ? (
              <img className="cover-image-preview" src={coverImage} alt="Pratinjau sampul" />
            ) : null}
            <label className="btn">
              <input
                type="file"
                accept="image/*"
                className="visually-hidden"
                onChange={async (event) => {
                  const file = event.target.files?.[0];
                  event.target.value = "";
                  if (!file) return;
                  try {
                    const source = await readCover(file);
                    setCoverSource(source);
                    setCropSource(source);
                    setCropError("");
                    setCropOpen(true);
                  } catch (error) {
                    setCoverError(
                      error instanceof Error ? error.message : "Gambar tidak bisa dibaca.",
                    );
                  }
                }}
              />
              {coverImage ? "Ganti gambar sampul" : "Pasang gambar sampul"}
            </label>
            {coverImage ? (
              <button
                type="button"
                className="btn"
                onClick={() => {
                  setCropSource(coverSource || coverImage);
                  setCropError("");
                  setCropOpen(true);
                }}
              >
                <Crop size={16} />
                Atur potongan sampul
              </button>
            ) : null}
            {coverImage ? (
              <button
                type="button"
                className="btn btn-ghost"
                onClick={() => {
                  setCoverImage("");
                  setCoverSource("");
                }}
              >
                <Trash2 size={16} />
                Hapus gambar
              </button>
            ) : null}
          </div>
          {coverError ? <p className="hint hint-danger">{coverError}</p> : null}
          {cropError ? <p className="hint hint-danger">{cropError}</p> : null}
        </div>
      </form>
      <CoverCropDialog
        open={cropOpen}
        source={cropSource}
        onCancel={() => setCropOpen(false)}
        onApply={(dataUrl) => {
          if (dataUrl) {
            setCoverImage(dataUrl);
            setCoverSource(cropSource);
          }
          setCropOpen(false);
        }}
      />
      {coverImage ? (
        <p className="hint cover-source-note">
          <ImagePlus size={14} aria-hidden="true" /> Potongan bisa diatur ulang kapan saja.
        </p>
      ) : null}
    </Modal>
  );
}
