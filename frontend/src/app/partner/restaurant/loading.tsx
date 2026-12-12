import { Skeleton } from "@/components/ui/skeleton";

export default function PartnerRestaurantLoading() {
  return (
    <main className="mx-auto max-w-2xl space-y-5 px-4 py-8 sm:px-6">
      <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
      <Skeleton className="h-[30rem] w-full rounded-[var(--radius-xl)]" />
    </main>
  );
}
