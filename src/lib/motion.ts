/**
 * Token gerak dan hook animasi masuk yang selaras dengan Android (Motion.kt).
 * Semua animasi berhenti bila pengguna memilih prefers-reduced-motion.
 *
 * Durasi masuk dikunci 450-600 ms dengan kurva ease-out lembut; keluar
 * 180-220 ms. Item daftar memakai scroll-reveal: muncul saat masuk viewport
 * (fade + rise + stagger) dan memudar saat keluar lewat atas layar.
 */

import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { planRevealEnter, planRevealExit } from "./reveal";

export const EASE_OUT = "cubic-bezier(0.05, 0.7, 0.1, 1)";
export const EASE_EXIT = "cubic-bezier(0.3, 0, 0.8, 0.15)";
export const EASE_STANDARD = "cubic-bezier(0.2, 0, 0, 1)";
export const EASE_SOFT = "cubic-bezier(0.22, 1, 0.36, 1)";
export const EASE_IN_OUT = "cubic-bezier(0.65, 0, 0.35, 1)";
export const BAR_EASE = "cubic-bezier(0.5, 0, 0.9, 0.55)";
export const SPRING_EASE = "cubic-bezier(0.22, 1.12, 0.36, 1)";

export const ENTER_MIN_MS = 450;
export const ENTER_MAX_MS = 600;
export const ENTER_MS = 560;
export const EXIT_MS = 200;
export const STAGGER_MIN_MS = 24;
export const STAGGER_MAX_MS = 40;
export const STAGGER_MS = 28;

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

function clampEnter(ms: number | undefined): number {
  const value = ms ?? ENTER_MS;
  return Math.min(ENTER_MAX_MS, Math.max(ENTER_MIN_MS, value));
}

function clampStagger(ms: number | undefined): number {
  const value = ms ?? STAGGER_MS;
  return Math.min(STAGGER_MAX_MS, Math.max(STAGGER_MIN_MS, value));
}

/**
 * Gerbang animasi masuk per layar. Bernilai true selama total durasi
 * (delay + maxIndex*stagger + duration + tail) belum lewat, lalu false agar
 * elemen tidak menunggu lebih lama. Elemen tetap dianimasikan oleh reveal
 * saat masuk viewport.
 */
export function useEntranceGate(
  options: GateOptions,
  reduced: boolean,
): boolean {
  const { key = "screen", maxIndex, duration, stagger, delay = 0, tail = 100 } = options;
  const [open, setOpen] = useState(false);
  const keyRef = useRef(key);
  useEffect(() => {
    keyRef.current = key;
    if (reduced) {
      setOpen(false);
      return;
    }
    setOpen(true);
    const total = delay + maxIndex * stagger + clampEnter(duration) + tail;
    const timer = window.setTimeout(() => setOpen(false), total + 30);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, reduced, maxIndex, duration, stagger, delay, tail]);
  return open && !reduced;
}

/** Kelas bungkus editor: animasi masuk sekali saat mount, bukan scroll-reveal. */
export function editorWrapClassName(preview: boolean, reduced: boolean): string {
  return ["editor-wrap", preview ? "editor-wrap--preview" : "", reduced ? "" : "editor-enter"]
    .filter(Boolean)
    .join(" ");
}

/** Gaya CSS untuk satu elemen yang ikut animasi masuk. */
export function entranceStyle(
  play: boolean,
  spec: EntranceSpec,
): React.CSSProperties | undefined {
  if (!play) return undefined;
  const index = spec.index ?? 0;
  const maxIndex = spec.maxIndex ?? 6;
  const stagger = clampStagger(spec.stagger);
  const delay = (spec.delay ?? 0) + Math.min(index, maxIndex) * stagger;
  const distance = spec.distance ?? 18;
  const from = spec.from ?? "TOP";
  const axis =
    from === "TOP" || from === "BOTTOM" ? "Y" : "X";
  const sign = from === "TOP" || from === "START" ? -1 : 1;
  const style: Record<string, string | number> = {
    "--enter-duration": `${clampEnter(spec.duration)}ms`,
    "--enter-delay": `${delay}ms`,
    // Semua scroll-reveal memakai kurva lembut yang sama dengan Android.
    "--enter-easing": EASE_SOFT,
    "--enter-x": axis === "X" ? `${sign * distance}px` : "0px",
    "--enter-y": axis === "Y" ? `${sign * distance}px` : "0px",
    "--enter-scale": spec.scale ?? 1,
  };
  return style as React.CSSProperties;
}

/** Gaya batang grafik 7 hari: tumbuh dari bawah dengan kurva lambat-ke-cepat. */
export function barEntranceStyle(index: number): React.CSSProperties {
  return {
    "--bar-delay": `${150 + Math.min(index, 6) * STAGGER_MS}ms`,
    "--bar-duration": `${ENTER_MS}ms`,
    "--bar-easing": BAR_EASE,
  } as React.CSSProperties;
}

/**
 * Scroll-reveal global untuk semua elemen `.enter` yang bisa digulir.
 * - Masuk viewport: fade + rise + stagger (IntersectionObserver).
 * - Keluar lewat atas: pudar bertahap mengikuti posisi (rAF + scroll pasif).
 * - prefers-reduced-motion atau tanpa IntersectionObserver: tidak memasang
 *   kelas apa pun; konten tetap terlihat statis.
 * Kelas reveal-ready tidak pernah menyembunyikan .enter; animasi masuk baru
 * dipasang lewat .is-in setelah elemen benar-benar diamati masuk viewport.
 * Elemen `.enter` yang baru saja dipasang ikut diamati setelah DOM berubah.
 */
export function useScrollReveal(key?: unknown): void {
  // Layout effect memasang reveal-ready sebelum cat dasar, jadi item belum
  // sempat terlihat lalu berkedip hilang saat animasi masuk dimulai.
  useLayoutEffect(() => {
    if (typeof window === "undefined" || typeof IntersectionObserver === "undefined") {
      return;
    }
    const root = document.documentElement;
    const media = window.matchMedia("(prefers-reduced-motion: reduce)");
    const revealed = new Set<Element>();
    const observed = new WeakSet<Element>();
    let seen = new WeakSet<Element>();
    let observer: IntersectionObserver | null = null;
    let mutation: MutationObserver | null = null;
    let frame = 0;

    const clearElement = (el: Element, forget = false) => {
      el.classList.remove("is-in", "is-out", "is-leaving");
      if (forget) el.classList.remove("is-seen");
      const html = el as HTMLElement;
      html.style.removeProperty("--reveal-delay");
      html.style.removeProperty("--reveal-exit");
    };

    const revealAllNow = () => {
      root.classList.remove("reveal-ready");
      document.querySelectorAll(".enter").forEach((el) => clearElement(el, true));
      revealed.clear();
      seen = new WeakSet<Element>();
    };

    const onScroll = () => {
      if (frame) return;
      frame = window.requestAnimationFrame(() => {
        frame = 0;
        const viewport = window.innerHeight || 1;
        revealed.forEach((el) => {
          if (el.classList.contains("enter--stay")) return;
          const rect = el.getBoundingClientRect();
          const html = el as HTMLElement;
          if (rect.top < 0 && rect.bottom > 0) {
            const span = Math.max(48, Math.min(rect.height * 0.55, viewport * 0.3));
            const fade = Math.max(0, Math.min(1, 1 + rect.top / span));
            el.classList.add("is-leaving");
            html.style.setProperty("--reveal-exit", fade.toFixed(3));
          } else if (el.classList.contains("is-leaving")) {
            el.classList.remove("is-leaving");
            html.style.removeProperty("--reveal-exit");
          }
        });
      });
    };

    const scan = () => {
      if (!observer) return;
      document.querySelectorAll(".enter").forEach((el) => {
        if (observed.has(el)) return;
        observed.add(el);
        observer?.observe(el);
      });
    };

    const start = () => {
      if (media.matches) {
        revealAllNow();
        return;
      }
      root.classList.add("reveal-ready");
      observer = new IntersectionObserver(
        (entries) => {
          let batch = 0;
          entries.forEach((entry) => {
            const el = entry.target;
            const html = el as HTMLElement;
            if (entry.isIntersecting) {
              el.classList.remove("is-out", "is-leaving");
              html.style.removeProperty("--reveal-exit");
              const plan = planRevealEnter(seen.has(el));
              if (plan.seen) seen.add(el);
              if (plan.animate) {
                const delay = Math.min(batch, 6) * STAGGER_MS;
                batch += 1;
                html.style.setProperty("--reveal-delay", `${delay}ms`);
                el.classList.add("is-seen", "is-in");
              } else {
                // Sudah pernah terlihat: tampil lagi tanpa animasi masuk ulang.
                el.classList.remove("is-in");
                html.style.removeProperty("--reveal-delay");
                el.classList.add("is-seen");
              }
              revealed.add(el);
            } else {
              const exit = planRevealExit(
                seen.has(el),
                entry.boundingClientRect.top < 0,
                el.classList.contains("enter--stay"),
              );
              revealed.delete(el);
              if (exit === "out") {
                el.classList.remove("is-in", "is-leaving");
                html.style.removeProperty("--reveal-delay");
                html.style.removeProperty("--reveal-exit");
                el.classList.add("is-out");
              } else if (exit === "seen") {
                // Sudah terlihat dan masih di bawah viewport: jangan sembunyikan.
                el.classList.remove("is-in", "is-leaving", "is-out");
                html.style.removeProperty("--reveal-delay");
                html.style.removeProperty("--reveal-exit");
              } else {
                // Belum pernah terlihat: siap untuk muncul saat digulir.
                el.classList.remove("is-in", "is-leaving", "is-out");
                html.style.removeProperty("--reveal-delay");
                html.style.removeProperty("--reveal-exit");
              }
            }
          });
          onScroll();
        },
        { root: null, rootMargin: "0px 0px -4% 0px", threshold: 0.08 },
      );
      scan();
      mutation = new MutationObserver((records) => {
        let dirty = false;
        for (const record of records) {
          record.addedNodes.forEach((node) => {
            if (!(node instanceof Element)) return;
            if (node.matches(".enter") || node.querySelector(".enter")) dirty = true;
          });
        }
        if (dirty) scan();
      });
      mutation.observe(document.body, { childList: true, subtree: true });
      window.addEventListener("scroll", onScroll, { passive: true });
      window.addEventListener("resize", onScroll);
      onScroll();
    };

    const stop = () => {
      observer?.disconnect();
      observer = null;
      mutation?.disconnect();
      mutation = null;
      window.removeEventListener("scroll", onScroll);
      window.removeEventListener("resize", onScroll);
      if (frame) {
        window.cancelAnimationFrame(frame);
        frame = 0;
      }
    };

    const onMediaChange = () => {
      stop();
      if (media.matches) {
        revealAllNow();
      } else {
        start();
      }
    };

    start();
    media.addEventListener("change", onMediaChange);
    return () => {
      media.removeEventListener("change", onMediaChange);
      stop();
    };
  }, [key]);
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
