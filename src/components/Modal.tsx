import { useEffect, useRef, useState, type ReactNode } from "react";
import { X } from "lucide-react";

interface ModalProps {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: string;
  children?: ReactNode;
  footer?: ReactNode;
  size?: "md" | "lg";
  /** Lembar bawah di ponsel, dialog di tengah di layar lebar. */
  sheet?: boolean;
  headerAction?: ReactNode;
}

const FOCUSABLE =
  'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

export function Modal({
  open,
  onClose,
  title,
  description,
  children,
  footer,
  size = "md",
  sheet = false,
  headerAction,
}: ModalProps) {
  const panelRef = useRef<HTMLDivElement>(null);
  // onClose baru dibuat tiap render; simpan di ref supaya efek tidak dijalankan
  // ulang tiap ketikan dan fokus input di dalam dialog tidak direbut panel.
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;

  useEffect(() => {
    if (!open) return;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    const panel = panelRef.current;
    if (panel && !panel.contains(document.activeElement)) panel.focus();
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        onCloseRef.current();
        return;
      }
      if (event.key !== "Tab" || !panelRef.current) return;
      const nodes = Array.from(panelRef.current.querySelectorAll<HTMLElement>(FOCUSABLE)).filter(
        (node) => node.offsetParent !== null,
      );
      if (nodes.length === 0) return;
      const first = nodes[0];
      const last = nodes[nodes.length - 1];
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    };
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  if (!open) return null;

  return (
    <div
      className={`modal-backdrop${sheet ? " modal-backdrop--sheet" : ""}`}
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <div
        className={`modal modal--${size}${sheet ? " modal--sheet" : ""}`}
        role="dialog"
        aria-modal="true"
        aria-labelledby="modal-title"
        aria-describedby={description ? "modal-description" : undefined}
        tabIndex={-1}
        ref={panelRef}
      >
        <header className="modal-head">
          <div className="modal-head-text">
            <h2 id="modal-title" className="modal-title">
              {title}
            </h2>
            {description ? (
              <p className="modal-desc" id="modal-description">
                {description}
              </p>
            ) : null}
          </div>
          {headerAction}
          <button type="button" className="icon-btn modal-close" onClick={onClose} aria-label="Tutup dialog">
            <X size={18} />
          </button>
        </header>
        {children ? <div className="modal-body">{children}</div> : null}
        {footer ? <footer className="modal-foot">{footer}</footer> : null}
      </div>
    </div>
  );
}

interface ConfirmDialogProps {
  open: boolean;
  title: string;
  message: string;
  confirmLabel?: string;
  cancelLabel?: string;
  danger?: boolean;
  onConfirm: () => void;
  onClose: () => void;
}

export function ConfirmDialog({
  open,
  title,
  message,
  confirmLabel = "Lanjutkan",
  cancelLabel = "Batal",
  danger = true,
  onConfirm,
  onClose,
}: ConfirmDialogProps) {
  return (
    <Modal
      open={open}
      onClose={onClose}
      title={title}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={onClose}>
            {cancelLabel}
          </button>
          <button
            type="button"
            className={`btn ${danger ? "btn-danger" : "btn-primary"}`}
            onClick={() => {
              onConfirm();
              onClose();
            }}
          >
            {confirmLabel}
          </button>
        </>
      }
    >
      <p className="dialog-message">{message}</p>
    </Modal>
  );
}

interface TypeToConfirmDialogProps {
  open: boolean;
  title: string;
  message: string;
  keyword?: string;
  confirmLabel: string;
  onConfirm: () => void;
  onClose: () => void;
}

/** Dialog berbahaya yang menuntut pengguna mengetik kata kunci. */
export function TypeToConfirmDialog({
  open,
  title,
  message,
  keyword = "HAPUS",
  confirmLabel,
  onConfirm,
  onClose,
}: TypeToConfirmDialogProps) {
  const [value, setValue] = useState("");
  useEffect(() => {
    if (open) setValue("");
  }, [open]);
  const matched = value.trim() === keyword;
  return (
    <Modal
      open={open}
      onClose={onClose}
      title={title}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={onClose}>
            Batal
          </button>
          <button
            type="button"
            className="btn btn-danger"
            disabled={!matched}
            onClick={() => {
              onConfirm();
              onClose();
            }}
          >
            {confirmLabel}
          </button>
        </>
      }
    >
      <p className="dialog-message">{message}</p>
      <label className="field">
        <span className="field-label">Ketik {keyword} untuk melanjutkan</span>
        <input
          className="input"
          value={value}
          autoComplete="off"
          onChange={(event) => setValue(event.target.value)}
          placeholder={keyword}
        />
      </label>
    </Modal>
  );
}
