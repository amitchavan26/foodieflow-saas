"use client";

import { RouteErrorView } from "@/components/RouteErrorView";

export default function RestaurantRouteError({
  error,
  reset,
}: {
  error: Error & { digest?: string };
  reset: () => void;
}) {
  return <RouteErrorView error={error} reset={reset} title="Failed to load restaurant" />;
}
