import { useEffect, useRef, useState } from "react";
import { Crop, RotateCcw, ZoomIn } from "lucide-react";
import { Modal } from "./Modal";

/** Kotak potong 3:4, sama dengan sampul ekspor. */
const FRAME_WIDTH = 300;
const FRAME_HEIGHT = 400;
const OUTPUT_WIDTH = 900;
const OUTPUT_HEIGHT = 1200;
const MAX_ZOOM = 4;

interface Frame {
  zoom: number;
  x: number;
  y: number;
}

interface Size {
  width: number;
  height: number;
}

function clampFrame(frame: Frame, size: Size): Frame {
  const scale = Math.max(FRAME_WIDTH / size.width, FRAME_HEIGHT / size.height) * frame.zoom;
  const width = size.width * scale;
  const height = size.height * scale;
  const minX = Math.min(0, FRAME_WIDTH - width);
  const minY = Math.min(0, FRAME_HEIGHT - height);
  return {
    zoom: frame.zoom,
    x: Math.max(minX, Math.min(0, frame.x)),
    y: Math.max(minY, Math.min(0, frame.y)),
  };
}

function centered(size: Size, zoom = 1): Frame {
  const scale = Math.max(FRAME_WIDTH / size.width, FRAME_HEIGHT / size.height) * zoom;
  return clampFrame(
    {
      zoom,
      x: (FRAME_WIDTH - size.width * scale) / 2,
      y: (FRAME_HEIGHT - size.height * scale) / 2,
    },
    size,
  );
}

interface CoverCropDialogProps {
  open: boolean;
  source: string;
  onCancel: () => void;
  onApply: (dataUrl: string) => void;
}

/**
 * Pengatur potongan sampul. Tarik gambar untuk menggeser, atur slider untuk
 * memperbesar. Hasilnya 900 × 1200 JPEG, siap dipakai di rak dan ekspor.
 */
export function CoverCropDialog({ open, source, onCancel, onApply }: CoverCropDialogProps) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const dragRef = useRef<{ x: number; y: number; frame: Frame } | null>(null);
  const [image, setImage] = useState<HTMLImageElement | null>(null);
  const [size, setSize] = useState<Size>({ width: FRAME_WIDTH, height: FRAME_HEIGHT });
  const [frame, setFrame] = useState<Frame>({ zoom: 1, x: 0, y: 0 });
  const [error, setError] = useState("");

  useEffect(() => {
    if (!open) return;
    let active = true;
    setError("");
    setImage(null);
    const element = new Image();
    element.onload = () => {
      if (!active) return;
      const next = { width: element.naturalWidth, height: element.naturalHeight };
      setSize(next);
      setFrame(centered(next));
      setImage(element);
    };
    element.onerror = () => {
      if (active) setError("Gambar tidak bisa dibaca.");
    };
    element.src = source;
    return () => {
      active = false;
    };
  }, [open, source]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas || !image) return;
    const ratio = Math.min(2, window.devicePixelRatio || 1);
    canvas.width = FRAME_WIDTH * ratio;
    canvas.height = FRAME_HEIGHT * ratio;
    const context = canvas.getContext("2d");
    if (!context) return;
    context.setTransform(ratio, 0, 0, ratio, 0, 0);
    context.fillStyle = "#12100d";
    context.fillRect(0, 0, FRAME_WIDTH, FRAME_HEIGHT);
    const scale = Math.max(FRAME_WIDTH / size.width, FRAME_HEIGHT / size.height) * frame.zoom;
    context.imageSmoothingQuality = "high";
    context.drawImage(image, frame.x, frame.y, size.width * scale, size.height * scale);
  }, [image, frame, size]);

  const zoomTo = (zoom: number) => {
    setFrame((current) => {
      const clamped = Math.max(1, Math.min(MAX_ZOOM, zoom));
      const scaleBefore =
        Math.max(FRAME_WIDTH / size.width, FRAME_HEIGHT / size.height) * current.zoom;
      const scaleAfter =
        Math.max(FRAME_WIDTH / size.width, FRAME_HEIGHT / size.height) * clamped;
      // Titik tengah kotak tetap di tempat yang sama saat zoom berubah.
      const centerX = (FRAME_WIDTH / 2 - current.x) / scaleBefore;
      const centerY = (FRAME_HEIGHT / 2 - current.y) / scaleBefore;
      return clampFrame(
        {
          zoom: clamped,
          x: FRAME_WIDTH / 2 - centerX * scaleAfter,
          y: FRAME_HEIGHT / 2 - centerY * scaleAfter,
        },
        size,
      );
    });
  };

  const apply = () => {
    if (!image) return;
    const scale = Math.max(FRAME_WIDTH / size.width, FRAME_HEIGHT / size.height) * frame.zoom;
    const sourceWidth = FRAME_WIDTH / scale;
    const sourceHeight = FRAME_HEIGHT / scale;
    const sourceX = Math.max(0, Math.min(size.width - sourceWidth, -frame.x / scale));
    const sourceY = Math.max(0, Math.min(size.height - sourceHeight, -frame.y / scale));
    const canvas = document.createElement("canvas");
    canvas.width = OUTPUT_WIDTH;
    canvas.height = OUTPUT_HEIGHT;
    const context = canvas.getContext("2d");
    if (!context) {
      setError("Peramban ini tidak bisa memotong gambar.");
      return;
    }
    context.imageSmoothingQuality = "high";
    context.drawImage(
      image,
      sourceX,
      sourceY,
      sourceWidth,
      sourceHeight,
      0,
      0,
      OUTPUT_WIDTH,
      OUTPUT_HEIGHT,
    );
    onApply(canvas.toDataURL("image/jpeg", 0.9));
  };

  return (
    <Modal
      open={open}
      onClose={onCancel}
      title="Atur potongan sampul"
      description="Tarik gambar untuk menggeser. Geser slider untuk memperbesar. Hasil potongan berukuran 3:4."
      footer={
        <>
          <button type="button" className="btn" onClick={onCancel}>
            Batal
          </button>
          <button type="button" className="btn" onClick={() => setFrame(centered(size))}>
            <RotateCcw size={16} />
            Atur ulang
          </button>
          <button type="button" className="btn btn-primary" onClick={apply} disabled={!image}>
            <Crop size={16} />
            Pakai potongan
          </button>
        </>
      }
    >
      <div className="crop">
        <div className="crop-frame">
          <canvas
            ref={canvasRef}
            className="crop-canvas"
            onPointerDown={(event) => {
              event.currentTarget.setPointerCapture(event.pointerId);
              dragRef.current = { x: event.clientX, y: event.clientY, frame };
            }}
            onPointerMove={(event) => {
              const drag = dragRef.current;
              if (!drag) return;
              // Gambar bisa mengecil di layar sempit, jadi gerakan tetikus
              // dikembalikan ke ukuran kotak potong 300 × 400.
              const shown = event.currentTarget.getBoundingClientRect().width || FRAME_WIDTH;
              const ratio = FRAME_WIDTH / shown;
              const next = {
                zoom: drag.frame.zoom,
                x: drag.frame.x + (event.clientX - drag.x) * ratio,
                y: drag.frame.y + (event.clientY - drag.y) * ratio,
              };
              setFrame(clampFrame(next, size));
            }}
            onPointerUp={(event) => {
              dragRef.current = null;
              event.currentTarget.releasePointerCapture(event.pointerId);
            }}
            onPointerCancel={() => {
              dragRef.current = null;
            }}
            onWheel={(event) => {
              event.preventDefault();
              zoomTo(frame.zoom - event.deltaY * 0.002);
            }}
            role="img"
            aria-label="Pratinjau potongan sampul"
          />
          <span className="crop-corners" aria-hidden="true" />
        </div>
        <label className="crop-zoom">
          <ZoomIn size={16} aria-hidden="true" />
          <span className="visually-hidden">Perbesar gambar</span>
          <input
            type="range"
            min={1}
            max={MAX_ZOOM}
            step={0.01}
            value={frame.zoom}
            onChange={(event) => zoomTo(Number(event.target.value))}
          />
          <output>{frame.zoom.toFixed(1)}×</output>
        </label>
        {error ? <p className="hint hint-danger">{error}</p> : null}
      </div>
    </Modal>
  );
}
