/** Lima sampul gradien bawaan. Urutannya sama dengan indeks cover di data. */
export interface CoverPalette {
  name: string;
  top: string;
  bottom: string;
  ink: string;
  accent: string;
}

export const COVERS: CoverPalette[] = [
  { name: "Hijau libratamentum", top: "#1F6B5A", bottom: "#0F3F35", ink: "#F7F2E8", accent: "#F2C879" },
  { name: "Arang", top: "#2B3038", bottom: "#14171C", ink: "#F7F2E8", accent: "#9CC7BB" },
  { name: "Lumut", top: "#4F6040", bottom: "#2A3622", ink: "#F7F2E8", accent: "#E7D9A8" },
  { name: "Prem", top: "#5E3A5F", bottom: "#33203A", ink: "#F9F1F4", accent: "#F0C2C8" },
  { name: "Senja", top: "#B7793A", bottom: "#7A4421", ink: "#FFF6E8", accent: "#41230F" },
];

export function coverPalette(index: number): CoverPalette {
  return COVERS[((index % COVERS.length) + COVERS.length) % COVERS.length];
}

/** Ubah data URL gambar menjadi JPEG (opsional diperkecil), untuk DOCX/EPUB/PDF. */
export async function jpegFromDataUrl(
  dataUrl: string,
  maxWidth = 0,
): Promise<{ bytes: Uint8Array<ArrayBuffer>; width: number; height: number } | null> {
  const image = await loadImage(dataUrl);
  if (!image) return null;
  let width = image.naturalWidth || 900;
  let height = image.naturalHeight || 1200;
  if (maxWidth > 0 && width > maxWidth) {
    height = Math.round((height * maxWidth) / width);
    width = maxWidth;
  }
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext("2d");
  if (!ctx) return null;
  ctx.fillStyle = "#ffffff";
  ctx.fillRect(0, 0, width, height);
  ctx.drawImage(image, 0, 0, width, height);
  const data = canvas.toDataURL("image/jpeg", 0.9);
  const match = /^data:[^;]+;base64,(.*)$/.exec(data);
  if (!match) return null;
  const binary = atob(match[1]);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  return { bytes, width, height };
}

/** Gambar sampul data URL menjadi elemen Image, atau null bila rusak. */
export function loadImage(source: string): Promise<HTMLImageElement | null> {
  return new Promise((resolve) => {
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => resolve(null);
    image.src = source;
  });
}

export interface CoverData {
  image?: string;
  palette: CoverPalette;
  title: string;
  author: string;
}

/** Gambar sampul ke canvas: foto (cover penuh) atau sampul gradien buatan. */
export function drawCover(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  width: number,
  height: number,
  cover: CoverData,
  image: HTMLImageElement | null,
): void {
  if (image) {
    const scale = Math.max(width / image.naturalWidth, height / image.naturalHeight);
    const w = image.naturalWidth * scale;
    const h = image.naturalHeight * scale;
    ctx.save();
    ctx.beginPath();
    ctx.rect(x, y, width, height);
    ctx.clip();
    ctx.drawImage(image, x + (width - w) / 2, y + (height - h) / 2, w, h);
    ctx.restore();
    return;
  }
  const gradient = ctx.createLinearGradient(x, y, x + width, y + height);
  gradient.addColorStop(0, cover.palette.top);
  gradient.addColorStop(1, cover.palette.bottom);
  ctx.fillStyle = gradient;
  ctx.fillRect(x, y, width, height);
  ctx.strokeStyle = "rgba(255,255,255,0.18)";
  ctx.lineWidth = Math.max(2, width * 0.006);
  ctx.strokeRect(x + width * 0.06, y + height * 0.05, width * 0.88, height * 0.9);

  ctx.fillStyle = cover.palette.ink;
  ctx.textAlign = "left";
  ctx.textBaseline = "alphabetic";
  const titleSize = Math.max(28, width * 0.095);
  ctx.font = `700 ${titleSize}px Georgia, "Times New Roman", serif`;
  const maxWidth = width * 0.78;
  const words = (cover.title.trim() || "Tanpa judul").split(/\s+/);
  const lines: string[] = [];
  let current = "";
  for (const word of words) {
    const candidate = current ? `${current} ${word}` : word;
    if (ctx.measureText(candidate).width > maxWidth && current) {
      lines.push(current);
      current = word;
    } else {
      current = candidate;
    }
  }
  if (current) lines.push(current);
  const shown = lines.slice(0, 4);
  let cursor = y + height * 0.24;
  for (const line of shown) {
    ctx.fillText(line, x + width * 0.12, cursor);
    cursor += titleSize * 1.16;
  }
  ctx.fillStyle = cover.palette.accent;
  ctx.fillRect(x + width * 0.12, cursor - titleSize * 0.55, width * 0.18, Math.max(2, width * 0.008));
  if (cover.author.trim()) {
    ctx.fillStyle = cover.palette.ink;
    ctx.globalAlpha = 0.85;
    ctx.font = `400 ${Math.max(16, width * 0.038)}px system-ui, sans-serif`;
    ctx.fillText(cover.author.trim(), x + width * 0.12, cursor + titleSize * 0.5);
    ctx.globalAlpha = 1;
  }
}
