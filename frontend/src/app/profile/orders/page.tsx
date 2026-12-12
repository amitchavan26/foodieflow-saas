"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  Calendar,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  MapPin,
  Package,
} from "lucide-react";
import {
  fetchMyOrders,
  type OrderHistory,
  type PaginatedOrdersResponse,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import { formatINR, formatLocalDateTime, useIsMounted } from "@/lib/format";
import { getOrderStatusMeta } from "@/lib/orderStatus";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { EmptyState } from "@/components/ui/empty-state";
import { ErrorState } from "@/components/ui/error-state";
import { Skeleton } from "@/components/ui/skeleton";

const PAGE_SIZE = 20;

export default function MyOrdersPage() {
  const router = useRouter();
  const mounted = useIsMounted();
  const [orders, setOrders] = useState<OrderHistory[]>([]);
  const [loading, setLoading] = useState(true);
  const [expandedOrder, setExpandedOrder] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [currentPage, setCurrentPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const loadOrders = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const data: PaginatedOrdersResponse = await fetchMyOrders(currentPage, PAGE_SIZE);
      setOrders(data.content);
      setTotalPages(data.totalPages);
      setTotalElements(data.totalElements);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load orders");
    } finally {
      setLoading(false);
    }
  }, [currentPage]);

  useEffect(() => {
    if (!getToken()) {
      router.push("/login");
      return;
    }
    let cancelled = false;
    void fetchMyOrders(currentPage, PAGE_SIZE)
      .then((data: PaginatedOrdersResponse) => {
        if (!cancelled) {
          setOrders(data.content);
          setTotalPages(data.totalPages);
          setTotalElements(data.totalElements);
          setError("");
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load orders");
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [router, currentPage]);

  const pageTotalPaise = orders.reduce((sum, order) => sum + order.totalInCents, 0);
  const deliveredCount = orders.filter((o) => o.status === "DELIVERED").length;

  return (
    <main className="mx-auto max-w-4xl space-y-6 px-4 py-6 sm:px-6 sm:py-8">
      <header>
        <h1 className="text-2xl font-bold text-[var(--foreground)] sm:text-3xl">
          My Orders
        </h1>
        <p className="mt-1 text-sm text-[var(--muted)]">
          Track live progress and review past orders.
        </p>
      </header>

      {loading ? (
        <div className="space-y-4">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
            <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
            <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
          </div>
          <Skeleton className="h-36 w-full rounded-[var(--radius-xl)]" />
        </div>
      ) : error ? (
        <ErrorState
          title="Could not load order history"
          message={error}
          onRetry={() => void loadOrders()}
        />
      ) : (
        <>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <Card>
              <CardContent>
                <p className="text-xs font-medium text-[var(--muted)]">Total Orders</p>
                <p className="mt-1 text-2xl font-bold text-[var(--foreground)]">
                  {totalElements}
                </p>
              </CardContent>
            </Card>
            <Card>
              <CardContent>
                <p className="text-xs font-medium text-[var(--muted)]">
                  Delivered (this page)
                </p>
                <p className="mt-1 text-2xl font-bold text-[var(--foreground)]">
                  {deliveredCount}
                </p>
              </CardContent>
            </Card>
            <Card>
              <CardContent>
                <p className="text-xs font-medium text-[var(--muted)]">
                  Spent (this page)
                </p>
                <p className="mt-1 text-2xl font-bold text-[var(--foreground)]">
                  {formatINR(pageTotalPaise)}
                </p>
              </CardContent>
            </Card>
          </div>

          {orders.length === 0 ? (
            <EmptyState
              icon={<Package className="h-6 w-6" aria-hidden="true" />}
              title="No orders yet"
              description="Once you place an order, you can track it live and view receipts here."
              action={
                <Link href="/" className={buttonVariants({ variant: "primary" })}>
                  Browse restaurants
                </Link>
              }
            />
          ) : (
            <div className="space-y-3">
              {orders.map((order) => {
                const statusMeta = getOrderStatusMeta(order.status);
                const isExpanded = expandedOrder === order.id;

                return (
                  <Card key={order.id}>
                    <CardContent className="space-y-4">
                      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                        <div className="space-y-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="font-mono text-sm font-semibold text-[var(--foreground)]">
                              #{order.id.slice(0, 8)}
                            </span>
                            <Badge variant={statusMeta.tone}>{statusMeta.label}</Badge>
                          </div>
                          <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-[var(--muted)]">
                            <span className="inline-flex items-center gap-1">
                              <Calendar className="h-3.5 w-3.5" aria-hidden="true" />
                              {formatLocalDateTime(order.createdAt, mounted)}
                            </span>
                            <span className="inline-flex items-center gap-1">
                              <MapPin className="h-3.5 w-3.5" aria-hidden="true" />
                              <span className="line-clamp-1">{order.deliveryAddress}</span>
                            </span>
                          </div>
                        </div>

                        <div className="flex flex-wrap items-center gap-2">
                          <span className="mr-2 text-base font-bold text-[var(--foreground)]">
                            {formatINR(order.totalInCents)}
                          </span>
                          <Link
                            href={`/orders/${order.id}/track`}
                            className={buttonVariants({ variant: "outline", size: "sm" })}
                          >
                            Track
                          </Link>
                          <Button
                            variant="ghost"
                            size="sm"
                            aria-expanded={isExpanded}
                            onClick={() =>
                              setExpandedOrder(isExpanded ? null : order.id)
                            }
                          >
                            {isExpanded ? (
                              <>
                                Hide
                                <ChevronUp className="h-4 w-4" aria-hidden="true" />
                              </>
                            ) : (
                              <>
                                Details
                                <ChevronDown className="h-4 w-4" aria-hidden="true" />
                              </>
                            )}
                          </Button>
                        </div>
                      </div>

                      {isExpanded && (
                        <div className="space-y-2 border-t border-[var(--border-subtle)] pt-3 text-sm">
                          {order.rejectionReason && (
                            <p className="rounded-[var(--radius-md)] bg-[var(--danger-soft)] px-3 py-2 text-xs font-medium text-[var(--danger-soft-text)]">
                              Cancellation reason: {order.rejectionReason}
                            </p>
                          )}
                          <ul className="space-y-1.5">
                            {order.items.map((item, idx) => (
                              <li
                                key={`${order.id}-${idx}`}
                                className="flex justify-between text-[var(--muted)]"
                              >
                                <span>
                                  {item.quantity} × {item.name}
                                </span>
                                <span className="font-medium text-[var(--foreground)]">
                                  {formatINR(item.priceInCents * item.quantity)}
                                </span>
                              </li>
                            ))}
                          </ul>
                        </div>
                      )}
                    </CardContent>
                  </Card>
                );
              })}

              {totalPages > 1 && (
                <div className="flex items-center justify-between pt-2 text-sm text-[var(--muted)]">
                  <span>
                    Page {currentPage + 1} of {totalPages}
                  </span>
                  <div className="flex gap-2">
                    <Button
                      variant="outline"
                      size="sm"
                      disabled={currentPage === 0}
                      onClick={() => setCurrentPage((p) => Math.max(0, p - 1))}
                    >
                      <ChevronLeft className="h-4 w-4" aria-hidden="true" />
                      Previous
                    </Button>
                    <Button
                      variant="outline"
                      size="sm"
                      disabled={currentPage >= totalPages - 1}
                      onClick={() => setCurrentPage((p) => p + 1)}
                    >
                      Next
                      <ChevronRight className="h-4 w-4" aria-hidden="true" />
                    </Button>
                  </div>
                </div>
              )}
            </div>
          )}
        </>
      )}
    </main>
  );
}
