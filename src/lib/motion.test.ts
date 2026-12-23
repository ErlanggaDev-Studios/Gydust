import { describe, expect, it } from "vitest";
import {
  EASE_SOFT,
  ENTER_MAX_MS,
  ENTER_MIN_MS,
  ENTER_MS,
  EXIT_MS,
  editorWrapClassName,
  entranceStyle,
} from "./motion";
import { planRevealEnter, planRevealExit } from "./reveal";

describe("scroll-reveal", () => {
  it("durasi masuk 450-600 ms dan keluar 180-220 ms", () => {
    expect(ENTER_MIN_MS).toBe(450);
    expect(ENTER_MAX_MS).toBe(600);
    expect(ENTER_MS).toBeGreaterThanOrEqual(450);
    expect(ENTER_MS).toBeLessThanOrEqual(600);
    expect(EXIT_MS).toBeGreaterThanOrEqual(180);
    expect(EXIT_MS).toBeLessThanOrEqual(220);
  });

  it("semua item masuk memakai easing lembut yang sama", () => {
    const style = entranceStyle(true, {
      index: 2,
      duration: 200,
      easing: "cubic-bezier(0, 0, 0, 0)",
    }) as Record<string, string>;
    expect(style["--enter-easing"]).toBe(EASE_SOFT);
    const duration = Number.parseFloat(style["--enter-duration"]);
    expect(duration).toBeGreaterThanOrEqual(450);
    expect(duration).toBeLessThanOrEqual(600);
  });

  it("item pertama kali masuk dianimasikan, item yang sudah terlihat tidak diulang", () => {
    expect(planRevealEnter(false)).toEqual({ animate: true, seen: true });
    expect(planRevealEnter(true)).toEqual({ animate: false, seen: true });
  });

  it("keluar atas memudar, kembali dari atas tidak memicu animasi masuk lagi", () => {
    expect(planRevealExit(true, true)).toBe("out");
    expect(planRevealExit(true, false)).toBe("seen");
    expect(planRevealExit(false, true)).toBe("hidden");
  });

  it("kartu Setelan (enter--stay) tetap penuh saat keluar layar dan tidak memudar sendiri", () => {
    expect(planRevealExit(true, true, true)).toBe("seen");
    expect(planRevealExit(true, false, true)).toBe("seen");
    expect(planRevealExit(false, true, true)).toBe("hidden");
  });

  it("bungkus editor tidak memakai scroll-reveal .enter dan kelasnya stabil", () => {
    const normal = editorWrapClassName(false, false);
    expect(normal.split(" ")).not.toContain("enter");
    expect(normal.split(" ")).toContain("editor-enter");
    expect(editorWrapClassName(false, false)).toBe(normal);
    expect(editorWrapClassName(true, false).split(" ")).toContain("editor-wrap--preview");
    expect(editorWrapClassName(false, true).split(" ")).not.toContain("editor-enter");
  });
});
