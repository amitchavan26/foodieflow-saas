import * as React from "react";
import { cn } from "@/lib/utils";

export function Skeleton({
  className,
  ...props
}: React.HTMLAttributes<HTMLDivElement>) {
  return (
    <div
      aria-hidden="true"
      className={cn(
        "animate-pulse rounded-[var(--radius-md)] bg-[var(--surface-muted)]",
        className,
      )}
      {...props}
    />
  );
}

export function RestaurantCardSkeleton() {
  return (
    <div
      aria-hidden="true"
      className="flex flex-col gap-4 rounded-[var(--radius-xl)] border border-[var(--border-subtle)] bg-[var(--surface)] p-4 sm:flex-row sm:items-center"
    >
      <Skeleton className="h-16 w-16 shrink-0 rounded-[var(--radius-lg)]" />
      <div className="flex-1 space-y-2.5">
        <Skeleton className="h-5 w-44" />
        <Skeleton className="h-4 w-64 max-w-full" />
        <div className="flex gap-2">
          <Skeleton className="h-5 w-20 rounded-full" />
          <Skeleton className="h-5 w-16 rounded-full" />
        </div>
      </div>
      <Skeleton className="h-11 w-full rounded-[var(--radius-md)] sm:w-28" />
    </div>
  );
}
