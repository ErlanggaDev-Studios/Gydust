/** Keputusan murni untuk scroll-reveal: item yang sudah terlihat tidak dianimasikan ulang. */

export interface RevealEnterPlan {
  /** True hanya saat item pertama kali masuk viewport. */
  animate: boolean;
  /** True setelah item pernah terlihat. */
  seen: boolean;
}

export function planRevealEnter(alreadySeen: boolean): RevealEnterPlan {
  return { animate: !alreadySeen, seen: true };
}

export type RevealExitPlan = "out" | "seen" | "hidden";

/**
 * Saat item keluar viewport: item yang pernah terlihat di atas layar pudar
 * keluar; item yang sudah terlihat dan berada di bawah tetap siap tampil
 * tanpa animasi masuk ulang; item yang belum pernah terlihat kembali tersembunyi.
 */
export function planRevealExit(
  alreadySeen: boolean,
  aboveViewport: boolean,
  stayFull = false,
): RevealExitPlan {
  if (!alreadySeen) return "hidden";
  // Elemen dengan enter--stay tidak pernah memudar sendiri saat keluar layar;
  // pudarnya hanya lewat mask tepi area gulir, jadi tetap penuh selama terbaca.
  if (stayFull) return "seen";
  return aboveViewport ? "out" : "seen";
}
