import { Skeleton } from "@/components/ui/skeleton";

export default function RestaurantLoading() {
  return (
    <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">
      <Skeleton className="h-40 w-full rounded-[var(--radius-xl)]" />
      <div className="grid gap-6 md:grid-cols-3">
        <div className="space-y-4 md:col-span-2">
          <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
          <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
        </div>
        <Skeleton className="h-64 w-full rounded-[var(--radius-xl)]" />
      </div>
    </main>
  );
}
