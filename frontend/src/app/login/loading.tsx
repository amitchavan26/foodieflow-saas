import { Skeleton } from "@/components/ui/skeleton";

export default function LoginLoading() {
  return (
    <main className="mx-auto flex min-h-[calc(100vh-4rem)] max-w-md items-center px-4 py-10">
      <Skeleton className="h-96 w-full rounded-[var(--radius-xl)]" />
    </main>
  );
}
