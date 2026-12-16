import type { ReactNode } from "react";
import { ArrowLeft } from "lucide-react";

interface TopBarProps {
  title: string;
  subtitle?: string;
  onBack?: () => void;
  actions?: ReactNode;
}

export function TopBar({ title, subtitle, onBack, actions }: TopBarProps) {
  return (
    <header className="topbar">
      {onBack ? (
        <button type="button" className="icon-btn topbar-back" onClick={onBack} aria-label="Kembali">
          <ArrowLeft size={20} />
        </button>
      ) : null}
      <div className="topbar-main">
        <h1 className="topbar-title">{title}</h1>
        {subtitle ? <p className="topbar-sub">{subtitle}</p> : null}
      </div>
      {actions ? <div className="topbar-actions">{actions}</div> : null}
    </header>
  );
}

export function IconAction({
  label,
  onClick,
  children,
  danger = false,
}: {
  label: string;
  onClick: () => void;
  children: ReactNode;
  danger?: boolean;
}) {
  return (
    <button
      type="button"
      className={`icon-btn topbar-action${danger ? " topbar-action--danger" : ""}`}
      onClick={onClick}
      aria-label={label}
      title={label}
    >
      {children}
    </button>
  );
}
