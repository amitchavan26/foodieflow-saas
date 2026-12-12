import { Skeleton } from "@/components/ui/skeleton";

export default function TrackLoading() {
  return (
    <main className="mx-auto max-w-2xl space-y-4 px-4 py-8 sm:px-6">
      <Skeleton className="h-12 w-48" />
      <Skeleton className="h-96 w-full rounded-[var(--radius-xl)]" />
    </main>
  );
}
