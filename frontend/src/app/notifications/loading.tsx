import { Skeleton } from "@/components/ui/skeleton";

export default function NotificationsLoading() {
  return (
    <main className="mx-auto max-w-3xl space-y-4 px-4 py-8 sm:px-6">
      <Skeleton className="h-20 w-full rounded-[var(--radius-xl)]" />
      <Skeleton className="h-48 w-full rounded-[var(--radius-xl)]" />
    </main>
  );
}
