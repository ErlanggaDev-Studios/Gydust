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

export function navigate(path: string): void {
  const next = path.startsWith("#") ? path : `#/${path.replace(/^\/+/, "")}`;
  if (window.location.hash === next) {
    window.dispatchEvent(new Event(ROUTE_EVENT));
  } else {
    window.location.hash = next;
  }
}

export function back(): void {
  if (window.history.length > 1) window.history.back();
  else navigate("pustaka");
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
