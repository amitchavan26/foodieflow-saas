import { Suspense } from "react";
import RestaurantClient from "./RestaurantClient";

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
    <Suspense fallback={<div className="min-h-screen bg-gray-50 p-6" />}>
      <RestaurantPageContent params={params} />
    </Suspense>
  );
}