import { useEffect, useState } from "react";
import {
  SNACKBAR_EVENT,
  TOAST_EVENT,
  type SnackbarPayload,
  type ToastPayload,
  type ToastTone,
} from "../lib/toast";

interface Item extends ToastPayload {
  id: number;
}

interface Snack extends SnackbarPayload {
  id: number;
}

export function Toasts() {
  const [items, setItems] = useState<Item[]>([]);
  const [snack, setSnack] = useState<Snack | null>(null);

  useEffect(() => {
    let sequence = 0;
    let snackTimer = 0;
    const onToast = (event: Event) => {
      const detail = (event as CustomEvent<ToastPayload>).detail;
      sequence += 1;
      const id = sequence;
      setItems((prev) => [...prev.slice(-2), { id, ...detail }]);
      window.setTimeout(() => {
        setItems((prev) => prev.filter((item) => item.id !== id));
      }, 3600);
    };
    const onSnack = (event: Event) => {
      const detail = (event as CustomEvent<SnackbarPayload>).detail;
      sequence += 1;
      const id = sequence;
      setSnack({ id, ...detail });
      window.clearTimeout(snackTimer);
      snackTimer = window.setTimeout(
        () => setSnack((current) => (current && current.id === id ? null : current)),
        detail.duration ?? (detail.actionLabel ? 6500 : 3600),
      );
    };
    window.addEventListener(TOAST_EVENT, onToast);
    window.addEventListener(SNACKBAR_EVENT, onSnack);
    return () => {
      window.removeEventListener(TOAST_EVENT, onToast);
      window.removeEventListener(SNACKBAR_EVENT, onSnack);
      window.clearTimeout(snackTimer);
    };
  }, []);

  return (
    <>
      {snack ? (
        <div
          className={`snackbar${snack.tone === "danger" ? " snackbar--danger" : ""}`}
          role="status"
          aria-live="polite"
        >
          <span className="snackbar-text">{snack.message}</span>
          {snack.actionLabel && snack.onAction ? (
            <button
              type="button"
              className="snackbar-action"
              onClick={() => {
                const action = snack.onAction;
                setSnack(null);
                action?.();
              }}
            >
              {snack.actionLabel}
            </button>
          ) : null}
        </div>
      ) : null}
      <div className="toasts" role="status" aria-live="polite">
        {items.map((item) => (
          <div key={item.id} className={`toast toast--${item.tone as ToastTone}`}>
            {item.message}
          </div>
        ))}
      </div>
    </>
  );
}
