"use client";

import Link from "next/link";
import { ErrorState } from "@/components/ui/error-state";
import { buttonVariants } from "@/components/ui/button";

export function RouteErrorView({
  error,
  reset,
  title = "Unable to load page",
}: {
  error: Error & { digest?: string };
  reset: () => void;
  title?: string;
}) {
  return (
    <main className="mx-auto max-w-2xl px-4 py-12">
      <ErrorState
        title={title}
        message={error.message || "An unexpected error occurred while loading this page."}
        onRetry={reset}
        action={
          <Link href="/" className={buttonVariants({ variant: "outline" })}>
            Back to Home
          </Link>
        }
      />
    </main>
  );
}
