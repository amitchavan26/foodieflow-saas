"use client";

import { RouteErrorView } from "@/components/RouteErrorView";

export default function OwnerOrdersRouteError({
  error,
  reset,
}: {
  error: Error & { digest?: string };
  reset: () => void;
}) {
  return <RouteErrorView error={error} reset={reset} title="Could not load order board" />;
}
