import { Skeleton } from "@/components/ui/skeleton";

export default function DriverLoading() {
  return (
    <main className="mx-auto max-w-4xl space-y-5 px-4 py-8 sm:px-6">
      <Skeleton className="h-28 w-full rounded-[var(--radius-xl)]" />
      <Skeleton className="h-56 w-full rounded-[var(--radius-xl)]" />
      <Skeleton className="h-44 w-full rounded-[var(--radius-xl)]" />
    </main>
  );
}
