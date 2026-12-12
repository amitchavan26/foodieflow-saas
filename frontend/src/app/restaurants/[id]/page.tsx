import type { Metadata } from "next";
import { Suspense } from "react";
import RestaurantClient from "./RestaurantClient";
import { Skeleton } from "@/components/ui/skeleton";

export const metadata: Metadata = {
  title: "Restaurant Menu",
};

async function RestaurantPageContent({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return <RestaurantClient restaurantId={id} />;
}

export default function Page({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  return (
    <Suspense
      fallback={
        <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">
          <Skeleton className="h-36 w-full rounded-[var(--radius-xl)]" />
          <Skeleton className="h-64 w-full rounded-[var(--radius-xl)]" />
        </main>
      }
    >
      <RestaurantPageContent params={params} />
    </Suspense>
  );
}
