/**
 * Token gerak dan hook animasi masuk yang selaras dengan Android (Motion.kt).
 * Semua animasi berhenti bila pengguna memilih prefers-reduced-motion.
 */

import { useEffect, useMemo, useRef, useState } from "react";

export const EASE_OUT = "cubic-bezier(0.05, 0.7, 0.1, 1)";
export const EASE_STANDARD = "cubic-bezier(0.2, 0, 0, 1)";
export const EASE_SOFT = "cubic-bezier(0.22, 1, 0.36, 1)";
export const EASE_IN_OUT = "cubic-bezier(0.65, 0, 0.35, 1)";
export const BAR_EASE = "cubic-bezier(0.5, 0, 0.9, 0.55)";
export const SPRING_EASE = "cubic-bezier(0.22, 1.12, 0.36, 1)";

export type EntranceFrom = "TOP" | "START" | "END" | "BOTTOM";

export interface EntranceSpec {
  /** Urutan masuk; dihitung dari indeks elemen di layar. */
  index?: number;
  from?: EntranceFrom;
  /** Jarak geser dalam px (dp Android). */
  distance?: number;
  duration?: number;
  easing?: string;
  scale?: number;
  /** Jeda dasar sebelum elemen pertama masuk (ms). */
  delay?: number;
  /** Elemen di atas maxIndex tidak menunggu lebih lama. */
  maxIndex?: number;
  stagger?: number;
}

export interface GateOptions {
  key?: string | number;
  maxIndex: number;
  duration: number;
  stagger: number;
  delay?: number;
  tail?: number;
}

export function prefersReducedMotion(): boolean {
  return (
    typeof window !== "undefined" &&
    window.matchMedia("(prefers-reduced-motion: reduce)").matches
  );
}

export function useReducedMotion(): boolean {
  const [reduced, setReduced] = useState(prefersReducedMotion);
  useEffect(() => {
    const media = window.matchMedia("(prefers-reduced-motion: reduce)");
    const onChange = () => setReduced(media.matches);
    media.addEventListener("change", onChange);
    return () => media.removeEventListener("change", onChange);
  }, []);
  return reduced;
}

/**
 * Gerbang animasi masuk per layar. Bernilai true selama total durasi
 * (delay + maxIndex*stagger + duration + tail) belum lewat, lalu false agar
 * elemen kembali tanpa animasi (seperti EntranceGate di Android).
 */
export function useEntranceGate(
  options: GateOptions,
  reduced: boolean,
): boolean {
  const { key = "screen", maxIndex, duration, stagger, delay = 0, tail = 0 } = options;
  const [open, setOpen] = useState(false);
  const keyRef = useRef(key);
  useEffect(() => {
    keyRef.current = key;
    if (reduced) {
      setOpen(false);
      return;
    }
    setOpen(true);
    const total = delay + maxIndex * stagger + duration + tail;
    const timer = window.setTimeout(() => setOpen(false), total + 30);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, reduced, maxIndex, duration, stagger, delay, tail]);
  return open && !reduced;
}

/** Gaya CSS untuk satu elemen yang ikut animasi masuk. */
export function entranceStyle(
  play: boolean,
  spec: EntranceSpec,
): React.CSSProperties | undefined {
  if (!play) return undefined;
  const index = spec.index ?? 0;
  const maxIndex = spec.maxIndex ?? 6;
  const stagger = spec.stagger ?? 0;
  const delay = (spec.delay ?? 0) + Math.min(index, maxIndex) * stagger;
  const distance = spec.distance ?? 10;
  const from = spec.from ?? "TOP";
  const axis =
    from === "TOP" ? "Y" : from === "BOTTOM" ? "Y" : "X";
  const sign = from === "TOP" || from === "START" ? -1 : 1;
  const style: Record<string, string | number> = {
    "--enter-duration": `${spec.duration ?? 240}ms`,
    "--enter-delay": `${delay}ms`,
    "--enter-easing": spec.easing ?? EASE_STANDARD,
    "--enter-x": axis === "X" ? `${sign * distance}px` : "0px",
    "--enter-y": axis === "Y" ? `${sign * distance}px` : "0px",
    "--enter-scale": spec.scale ?? 1,
  };
  return style as React.CSSProperties;
}

/** Gaya batang grafik 7 hari: tumbuh dari bawah dengan kurva lambat-ke-cepat. */
export function barEntranceStyle(index: number): React.CSSProperties {
  return {
    "--bar-delay": `${150 + Math.min(index, 6) * 12}ms`,
    "--bar-duration": "260ms",
    "--bar-easing": BAR_EASE,
  } as React.CSSProperties;
}

/** Nilai angka yang naik dari 0 selama [duration] ms. */
export function useAnimatedCount(
  target: number,
  duration: number,
  fromZero: boolean,
  reduced: boolean,
): number {
  const [value, setValue] = useState(fromZero && !reduced ? 0 : target);
  const previous = useRef(target);
  useEffect(() => {
    if (reduced) {
      setValue(target);
      previous.current = target;
      return;
    }
    const start = fromZero ? 0 : previous.current;
    const delta = target - start;
    if (delta === 0) {
      setValue(target);
      return;
    }
    let frame = 0;
    const startedAt = performance.now();
    const tick = (now: number) => {
      const progress = Math.min(1, (now - startedAt) / duration);
      const eased = 1 - Math.pow(1 - progress, 3);
      setValue(Math.round(start + delta * eased));
      if (progress < 1) frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    previous.current = target;
    return () => cancelAnimationFrame(frame);
  }, [target, duration, fromZero, reduced]);
  return value;
}

/** Tentukan jenis tampilan dari lebar viewport dan kemampuan pointer. */
export type DisplayMode = "phone" | "desktop-mobile" | "desktop";

export function detectDisplayMode(): DisplayMode {
  const width = window.innerWidth;
  const coarse = window.matchMedia("(pointer: coarse)").matches;
  if (width >= 1024) return "desktop";
  if (width < 600 && coarse) return "phone";
  return "desktop-mobile";
}

export function useDisplayMode(): DisplayMode {
  const [mode, setMode] = useState<DisplayMode>(() => detectDisplayMode());
  useEffect(() => {
    const queries = [
      window.matchMedia("(max-width: 599px)"),
      window.matchMedia("(min-width: 1024px)"),
      window.matchMedia("(pointer: coarse)"),
      window.matchMedia("(pointer: fine)"),
    ];
    const update = () => {
      const next = detectDisplayMode();
      setMode(next);
      document.documentElement.dataset.display = next;
    };
    update();
    for (const query of queries) query.addEventListener("change", update);
    window.addEventListener("resize", update);
    return () => {
      for (const query of queries) query.removeEventListener("change", update);
      window.removeEventListener("resize", update);
    };
  }, []);
  return mode;
}

/** Identitas stabil untuk kunci gerbang animasi dari daftar. */
export function useGateKey(value: string): string {
  return useMemo(() => value, [value]);
}
