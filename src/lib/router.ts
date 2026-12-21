/** Router hash kecil untuk semua layar Libratamentum. */

export type Route =
  | { name: "library" }
  | { name: "book"; id: string }
  | { name: "editor"; id: string }
  | { name: "history"; id: string }
  | { name: "search"; query?: string }
  | { name: "stats" }
  | { name: "trash" }
  | { name: "settings" }
  | { name: "sync" }
  | { name: "fontpacks" }
  | { name: "notfound" };

const ROUTE_EVENT = "libratamentum:route";

export function parseRoute(hash = window.location.hash): Route {
  const clean = hash.replace(/^#\/?/, "");
  const [path, queryString = ""] = clean.split("?");
  const parts = path.split("/").filter(Boolean);
  const query = new URLSearchParams(queryString);
  if (parts.length === 0) return { name: "library" };
  const [head, id] = parts;
  switch (head) {
    case "pustaka":
    case "beranda":
      return { name: "library" };
    case "buku":
      return id ? { name: "book", id: decodeURIComponent(id) } : { name: "library" };
    case "tulis":
      return id ? { name: "editor", id: decodeURIComponent(id) } : { name: "library" };
    case "riwayat":
      return id ? { name: "history", id: decodeURIComponent(id) } : { name: "library" };
    case "cari":
      return { name: "search", query: query.get("q") ?? undefined };
    case "statistik":
      return { name: "stats" };
    case "sampah":
      return { name: "trash" };
    case "pengaturan":
      return { name: "settings" };
    case "sinkronisasi":
      return { name: "sync" };
    case "paket-font":
      return { name: "fontpacks" };
    default:
      return { name: "notfound" };
  }
}

const DEPTH_KEY = "libratamentumDepth";

/** Rak buku memakai alamat kanonik `#/`. Alias lama diarahkan ke sana. */
function routeUrl(path: string): string {
  const raw = path.startsWith("#") ? path.slice(1) : path;
  const clean = raw.replace(/^\/+/, "");
  if (clean === "" || clean === "pustaka" || clean === "beranda") return "#/";
  return `#/${clean}`;
}

/** Alamat kanonik untuk alias rak buku, atau null bila hash sudah benar. */
export function libraryAliasTarget(hash = window.location.hash): string | null {
  const clean = hash.replace(/^#\/?/, "").replace(/\/+$/, "");
  return clean === "pustaka" || clean === "beranda" ? "#/" : null;
}

/** Kedalaman riwayat di dalam aplikasi; 0 berarti halaman pertama yang dibuka. */
function historyDepth(): number {
  const state = window.history.state as Record<string, unknown> | null;
  const value = state?.[DEPTH_KEY];
  return typeof value === "number" && value > 0 ? value : 0;
}

export function navigate(path: string): void {
  const next = routeUrl(path);
  if (window.location.hash === next) {
    window.dispatchEvent(new Event(ROUTE_EVENT));
    return;
  }
  // Satu langkah maju dicatat dengan kedalaman, supaya tombol kembali tahu
  // apakah ada halaman aplikasi sebelumnya yang bisa dituju.
  window.history.pushState({ [DEPTH_KEY]: historyDepth() + 1 }, "", next);
  window.dispatchEvent(new Event(ROUTE_EVENT));
}

/**
 * Kembali satu langkah ke halaman sebelumnya. Bila halaman ini dibuka langsung
 * (tanpa riwayat aplikasi), ganti entri sekarang dengan [fallback] supaya tidak
 * menumpuk riwayat baru yang membuat tombol kembali bolak-balik.
 */
export function back(fallback = ""): void {
  if (historyDepth() > 0 && window.history.length > 1) {
    window.history.back();
    return;
  }
  const next = routeUrl(fallback);
  window.history.replaceState({ [DEPTH_KEY]: 0 }, "", next);
  window.dispatchEvent(new Event(ROUTE_EVENT));
}

export function useRoute(): Route {
  const [route, setRoute] = useStateRoute();
  useEffectRoute(() => setRoute(parseRoute()), [setRoute]);
  return route;
}

import { useEffect, useState } from "react";

function useStateRoute(): [Route, (route: Route) => void] {
  const [route, setRoute] = useState<Route>(() => parseRoute());
  return [route, setRoute];
}

function useEffectRoute(handler: () => void, deps: unknown[]): void {
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => {
    window.addEventListener("hashchange", handler);
    window.addEventListener(ROUTE_EVENT, handler);
    return () => {
      window.removeEventListener("hashchange", handler);
      window.removeEventListener(ROUTE_EVENT, handler);
    };
  }, deps);
}
