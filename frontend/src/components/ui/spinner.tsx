import { Loader2 } from "lucide-react";
import { cn } from "@/lib/utils";

export function Spinner({
  label = "Loading",
  className,
}: {
  label?: string;
  className?: string;
}) {
  return (
    <span role="status" aria-live="polite" className={cn("inline-flex items-center gap-2", className)}>
      <Loader2 className="h-5 w-5 animate-spin text-[var(--accent)]" aria-hidden="true" />
      <span className="sr-only">{label}</span>
    </span>
  );
}
