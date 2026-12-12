import * as React from "react";
import { cn } from "@/lib/utils";

export type BadgeVariant = "neutral" | "success" | "warning" | "danger" | "info" | "accent";

const BADGE_CLASSES: Record<BadgeVariant, string> = {
  neutral: "bg-[var(--surface-muted)] text-[var(--foreground)] border-[var(--border-subtle)]",
  success: "bg-[var(--success-soft)] text-[var(--success-soft-text)] border-transparent",
  warning: "bg-[var(--warning-soft)] text-[var(--warning-soft-text)] border-transparent",
  danger: "bg-[var(--danger-soft)] text-[var(--danger-soft-text)] border-transparent",
  info: "bg-[var(--info-soft)] text-[var(--info-soft-text)] border-transparent",
  accent: "bg-[var(--accent-soft)] text-[var(--accent-soft-text)] border-transparent",
};

export function Badge({
  variant = "neutral",
  className,
  children,
  ...props
}: React.HTMLAttributes<HTMLSpanElement> & { variant?: BadgeVariant }) {
  return (
    <span
      className={cn(
        "inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-xs font-semibold",
        BADGE_CLASSES[variant],
        className,
      )}
      {...props}
    >
      {children}
    </span>
  );
}
