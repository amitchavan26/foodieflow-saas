import { Skeleton } from "@/components/ui/skeleton";

export default function OrdersLoading() {
  return (
    <main className="mx-auto max-w-4xl space-y-5 px-4 py-8 sm:px-6">
      <Skeleton className="h-10 w-52" />
      <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
        <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
        <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
        <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
      </div>
      <Skeleton className="h-36 w-full rounded-[var(--radius-xl)]" />
    </main>
  );
}
