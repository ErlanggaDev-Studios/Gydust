import { useEffect, useRef, type ReactNode } from "react";
import { MoreVertical } from "lucide-react";

interface MenuProps {
  label: string;
  children: (close: () => void) => ReactNode;
  trigger?: ReactNode;
  className?: string;
}

export function Menu({ label, children, trigger, className = "" }: MenuProps) {
  const ref = useRef<HTMLDetailsElement>(null);

  useEffect(() => {
    const onPointerDown = (event: PointerEvent) => {
      if (ref.current && !ref.current.contains(event.target as Node)) {
        ref.current.open = false;
      }
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape" && ref.current?.open) {
        ref.current.open = false;
        ref.current.querySelector<HTMLElement>("summary")?.focus();
      }
    };
    document.addEventListener("pointerdown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("pointerdown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, []);

  // Panel bisa lebih lebar dari kartu. Geser panel supaya tetap di dalam layar.
  const placePanel = (element: HTMLDetailsElement) => {
    const panel = element.querySelector<HTMLElement>(".menu-panel");
    if (!panel) return;
    panel.style.left = "";
    panel.style.right = "";
    panel.style.transform = "";
    if (!element.open) return;
    const rect = panel.getBoundingClientRect();
    const margin = 8;
    const delta =
      rect.left < margin
        ? margin - rect.left
        : rect.right > window.innerWidth - margin
          ? window.innerWidth - margin - rect.right
          : 0;
    if (delta !== 0) {
      panel.style.left = "auto";
      panel.style.right = "0";
      panel.style.transform = `translateX(${delta}px)`;
    }
  };

  return (
    <details
      className={`menu ${className}`.trim()}
      ref={ref}
      onToggle={(event) => {
        const element = event.currentTarget;
        // Kartu rak buku punya stacking context sendiri; angkat kartu saat menu
        // terbuka supaya panelnya di atas semua kartu lain.
        element.closest<HTMLElement>(".book-row")?.classList.toggle("menu-open", element.open);
        requestAnimationFrame(() => placePanel(element));
      }}
    >
      <summary className="icon-btn menu-trigger" aria-label={label} title={label}>
        {trigger ?? <MoreVertical size={17} />}
      </summary>
      <div className="menu-panel" role="menu" aria-label={label}>
        {children(() => {
          if (ref.current) ref.current.open = false;
        })}
      </div>
    </details>
  );
}

interface MenuItemProps {
  children: ReactNode;
  icon?: ReactNode;
  onClick: () => void;
  danger?: boolean;
  disabled?: boolean;
}

export function MenuItem({ children, icon, onClick, danger, disabled }: MenuItemProps) {
  return (
    <button
      type="button"
      role="menuitem"
      className={`menu-item${danger ? " menu-item--danger" : ""}`}
      onClick={onClick}
      disabled={disabled}
    >
      {icon ? <span className="menu-item-icon">{icon}</span> : null}
      <span>{children}</span>
    </button>
  );
}

export function MenuSeparator() {
  return <div className="menu-sep" role="separator" />;
}

export function MenuLabel({ children }: { children: ReactNode }) {
  return <div className="menu-label">{children}</div>;
}
