import { Skeleton } from "@/components/ui/skeleton";

export default function OwnerDashboardLoading() {
  return (
    <main className="mx-auto max-w-5xl space-y-6 px-4 py-8 sm:px-6">
      <Skeleton className="h-28 w-full rounded-[var(--radius-xl)]" />
      <Skeleton className="h-96 w-full rounded-[var(--radius-xl)]" />
      <Skeleton className="h-64 w-full rounded-[var(--radius-xl)]" />
    </main>
  );
}
