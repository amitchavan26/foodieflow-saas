import Link from "next/link";
import { Compass } from "lucide-react";
import { EmptyState } from "@/components/ui/empty-state";
import { Button } from "@/components/ui/button";

export default function NotFoundPage() {
  return (
    <main className="mx-auto max-w-2xl px-4 py-16">
      <EmptyState
        icon={<Compass className="h-6 w-6" aria-hidden="true" />}
        title="Page not found"
        description="The restaurant, order, or page you requested could not be found."
        action={
          <Link href="/">
            <Button variant="primary">Browse restaurants</Button>
          </Link>
        }
      />
    </main>
  );
}
