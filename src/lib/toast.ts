export type ToastTone = "info" | "success" | "danger";

export interface ToastPayload {
  message: string;
  tone: ToastTone;
}

export interface SnackbarPayload {
  message: string;
  actionLabel?: string;
  onAction?: () => void;
  duration?: number;
  tone?: ToastTone;
}

export const TOAST_EVENT = "libratamentum:toast";
export const SNACKBAR_EVENT = "libratamentum:snackbar";

export function toast(message: string, tone: ToastTone = "info"): void {
  window.dispatchEvent(
    new CustomEvent<ToastPayload>(TOAST_EVENT, { detail: { message, tone } }),
  );
}

/** Pesan bawah dengan satu aksi, misalnya "Urungkan". */
export function showSnackbar(payload: SnackbarPayload): void {
  window.dispatchEvent(new CustomEvent<SnackbarPayload>(SNACKBAR_EVENT, { detail: payload }));
}
