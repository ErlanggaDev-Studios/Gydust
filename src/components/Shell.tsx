import type { ReactNode } from "react";
import {
  BarChart3,
  BookOpenText,
  LibraryBig,
  Search,
  Settings as SettingsIcon,
  Trash2,
} from "lucide-react";
import { navigate, useRoute } from "../lib/router";
import { useStore } from "../lib/store";

const NAV = [
  { key: "library", href: "", label: "Pustaka", icon: LibraryBig },
  { key: "search", href: "cari", label: "Cari", icon: Search },
  { key: "stats", href: "statistik", label: "Statistik", icon: BarChart3 },
  { key: "trash", href: "sampah", label: "Sampah", icon: Trash2 },
  { key: "settings", href: "pengaturan", label: "Setelan", icon: SettingsIcon },
] as const;

export function Shell({ children }: { children: ReactNode }) {
  const route = useRoute();
  const { data } = useStore();
  const activeKey =
    route.name === "book" || route.name === "editor" || route.name === "history"
      ? "library"
      : route.name === "sync" || route.name === "fontpacks"
        ? "settings"
        : route.name;
  const minimal = route.name === "editor";
  const deletedBookIds = new Set(data.books.filter((book) => book.deletedAt !== null).map((book) => book.id));
  const trashCount =
    deletedBookIds.size + data.chapters.filter((chapter) => chapter.deletedAt !== null && !deletedBookIds.has(chapter.bookId)).length;

  return (
    <div className={`app-shell${minimal ? " app-shell--minimal" : ""}`}>
      <aside className="sidebar" aria-label="Navigasi utama">
        <button type="button" className="sidebar-brand" onClick={() => navigate("")}>
          <span className="brand-mark" aria-hidden="true">
            <BookOpenText size={18} />
          </span>
          <span className="brand-text">
            <span className="brand-name">Gydust</span>
            <span className="brand-tag">Tulis tanpa kehilangan</span>
          </span>
        </button>
        <nav className="side-nav">
          {NAV.map((item) => {
            const Icon = item.icon;
            const active = activeKey === item.key;
            return (
              <button
                key={item.key}
                type="button"
                className={`side-item${active ? " side-item--active" : ""}`}
                onClick={() => navigate(item.href)}
                aria-current={active ? "page" : undefined}
              >
                <Icon size={18} className="side-icon" />
                <span className="side-label">{item.label}</span>
                {item.key === "trash" && trashCount > 0 ? (
                  <span className="side-badge">{trashCount}</span>
                ) : null}
              </button>
            );
          })}
        </nav>
        <div className="side-spacer" />
        <div className="side-card">
          <p className="side-card-title">Semua terbuka</p>
          <p className="side-card-text">Tidak ada akun, iklan, atau versi Pro. Datamu tinggal di perangkat ini.</p>
        </div>
        <p className="sidebar-foot">Gydust 1.7.2 · lokal-first</p>
      </aside>

      <main className="shell-main">{children}</main>

      {!minimal ? (
        <nav className="bottom-nav" aria-label="Navigasi bawah">
          {NAV.map((item) => {
            const Icon = item.icon;
            const active = activeKey === item.key;
            return (
              <button
                key={item.key}
                type="button"
                className={`bottom-item${active ? " bottom-item--active" : ""}`}
                onClick={() => navigate(item.href)}
                aria-current={active ? "page" : undefined}
              >
                <span className="bottom-icon-wrap">
                  <Icon size={20} />
                  {item.key === "trash" && trashCount > 0 ? (
                    <span className="bottom-badge">{trashCount > 9 ? "9+" : trashCount}</span>
                  ) : null}
                </span>
                <span className="bottom-label">{item.label}</span>
              </button>
            );
          })}
        </nav>
      ) : null}
    </div>
  );
}
