import { coverPalette } from "../lib/covers";

interface BookCoverProps {
  title: string;
  cover: number;
  coverImage: string;
  size?: "sm" | "md" | "lg";
  className?: string;
}

/** Sampul buku: gambar pengguna atau gradien bawaan dengan judul. */
export function BookCover({ title, cover, coverImage, size = "md", className = "" }: BookCoverProps) {
  const palette = coverPalette(cover);
  return (
    <div
      className={`cover cover--${size}${className ? ` ${className}` : ""}`}
      style={{
        background: coverImage ? palette.top : `linear-gradient(150deg, ${palette.top}, ${palette.bottom})`,
        color: palette.ink,
      }}
    >
      {coverImage ? (
        <img src={coverImage} alt="" className="cover-img" draggable={false} />
      ) : (
        <>
          <span className="cover-title">{title.trim() || "Tanpa judul"}</span>
          <span className="cover-mark" style={{ background: palette.accent }} aria-hidden="true" />
          <span className="cover-brand">libratamentum</span>
        </>
      )}
    </div>
  );
}
