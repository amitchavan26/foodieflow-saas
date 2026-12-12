"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  ArrowLeft,
  Check,
  ChefHat,
  Clock,
  Package,
  RefreshCw,
  Sparkles,
  X,
} from "lucide-react";
import {
  ApiError,
  acceptOwnerOrder,
  fetchOwnerOrders,
  fetchOwnerRestaurant,
  markOwnerOrderPreparing,
  markOwnerOrderReady,
  rejectOwnerOrder,
  type OwnerOrder,
  type OwnerRestaurant,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import { formatINR, formatLocalDateTime, useIsMounted } from "@/lib/format";
import { getOrderStatusMeta } from "@/lib/orderStatus";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Dialog } from "@/components/ui/dialog";
import { EmptyState } from "@/components/ui/empty-state";
import { ErrorState } from "@/components/ui/error-state";
import { Textarea } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { useToast } from "@/components/ui/toast";

const STATUS_FILTERS: { value: string; label: string }[] = [
  { value: "", label: "All Paid & Active" },
  { value: "PAID", label: "New (PAID)" },
  { value: "ACCEPTED", label: "Accepted" },
  { value: "PREPARING", label: "Preparing" },
  { value: "READY", label: "Ready" },
  { value: "CANCELLED", label: "Cancelled" },
];

const MAX_REJECT_REASON_LENGTH = 300;

export default function OwnerOrdersPage() {
  const router = useRouter();
  const mounted = useIsMounted();
  const { showToast } = useToast();

  const [restaurant, setRestaurant] = useState<OwnerRestaurant | null>(null);
  const [orders, setOrders] = useState<OwnerOrder[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>("");
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [lastUpdatedIso, setLastUpdatedIso] = useState<string | null>(null);
  const [busyOrderId, setBusyOrderId] = useState<string | null>(null);

  const [rejectTarget, setRejectTarget] = useState<OwnerOrder | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [rejectError, setRejectError] = useState<string | null>(null);

  const seenPaidIdsRef = useRef<Set<string> | null>(null);
  const [highlightedOrderIds, setHighlightedOrderIds] = useState<string[]>([]);

  const trackNewPaidOrders = useCallback((incoming: OwnerOrder[]) => {
    const paidIds = incoming.filter((o) => o.status === "PAID").map((o) => o.id);
    if (seenPaidIdsRef.current === null) {
      seenPaidIdsRef.current = new Set(paidIds);
      return;
    }
    const newlyArrived = paidIds.filter((id) => !seenPaidIdsRef.current!.has(id));
    for (const id of paidIds) {
      seenPaidIdsRef.current.add(id);
    }
    if (newlyArrived.length > 0) {
      setHighlightedOrderIds((prev) => Array.from(new Set([...prev, ...newlyArrived])));
    }
  }, []);

  const loadOrders = useCallback(
    async (restId: string, filter: string, silent = false) => {
      if (!silent) {
        setRefreshing(true);
      }
      try {
        const page = await fetchOwnerOrders(restId, filter || undefined, 0, 50);
        setOrders(page.content);
        trackNewPaidOrders(page.content);
        setLastUpdatedIso(new Date().toISOString());
        setError(null);
      } catch (err) {
        if (err instanceof ApiError && err.status === 401) {
          return;
        }
        setError(err instanceof Error ? err.message : "Failed to load orders");
      } finally {
        if (!silent) {
          setRefreshing(false);
        }
      }
    },
    [trackNewPaidOrders],
  );

  useEffect(() => {
    if (!getToken()) {
      router.push("/login");
      return;
    }

    let cancelled = false;
    fetchOwnerRestaurant()
      .then(async (rest) => {
        if (cancelled) return;
        setRestaurant(rest);
        const page = await fetchOwnerOrders(rest.id, statusFilter || undefined, 0, 50);
        if (cancelled) return;
        setOrders(page.content);
        trackNewPaidOrders(page.content);
        setLastUpdatedIso(new Date().toISOString());
        setError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        if (err instanceof ApiError && err.status === 401) {
          return;
        }
        setError(err instanceof Error ? err.message : "Failed to load owner orders");
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [router, statusFilter, trackNewPaidOrders]);

  useEffect(() => {
    if (!restaurant) return;
    const intervalId = window.setInterval(() => {
      if (document.visibilityState !== "hidden") {
        void loadOrders(restaurant.id, statusFilter, true);
      }
    }, 10_000);

    const handleVisibilityChange = () => {
      if (document.visibilityState === "visible") {
        void loadOrders(restaurant.id, statusFilter, true);
      }
    };
    document.addEventListener("visibilitychange", handleVisibilityChange);

    return () => {
      window.clearInterval(intervalId);
      document.removeEventListener("visibilitychange", handleVisibilityChange);
    };
  }, [restaurant, statusFilter, loadOrders]);

  const handleTransition = async (
    orderId: string,
    action: (restId: string, id: string) => Promise<OwnerOrder>,
    successTitle: string,
  ) => {
    if (!restaurant) return;
    setError(null);
    setBusyOrderId(orderId);
    try {
      const updated = await action(restaurant.id, orderId);
      setOrders((prev) => prev.map((o) => (o.id === orderId ? updated : o)));
      setHighlightedOrderIds((prev) => prev.filter((id) => id !== orderId));
      setLastUpdatedIso(new Date().toISOString());
      showToast({ variant: "success", title: successTitle });
      if (statusFilter) {
        await loadOrders(restaurant.id, statusFilter, true);
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to update order");
      await loadOrders(restaurant.id, statusFilter, true);
    } finally {
      setBusyOrderId(null);
    }
  };

  const handleConfirmReject = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!restaurant || !rejectTarget) return;
    const trimmed = rejectReason.trim();
    if (!trimmed) {
      setRejectError("Please provide a rejection reason (max 300 characters).");
      return;
    }
    if (trimmed.length > MAX_REJECT_REASON_LENGTH) {
      setRejectError("Rejection reason must be 300 characters or fewer.");
      return;
    }

    setRejectError(null);
    setError(null);
    setBusyOrderId(rejectTarget.id);
    try {
      const updated = await rejectOwnerOrder(restaurant.id, rejectTarget.id, trimmed);
      setOrders((prev) => prev.map((o) => (o.id === rejectTarget.id ? updated : o)));
      setHighlightedOrderIds((prev) => prev.filter((id) => id !== rejectTarget.id));
      setRejectTarget(null);
      setRejectReason("");
      setLastUpdatedIso(new Date().toISOString());
      showToast({
        variant: "info",
        title: "Order rejected",
        description: "Customer refund has been initiated.",
      });
      if (statusFilter) {
        await loadOrders(restaurant.id, statusFilter, true);
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setRejectError(err instanceof Error ? err.message : "Failed to reject order");
    } finally {
      setBusyOrderId(null);
    }
  };

  if (loading) {
    return (
      <main className="mx-auto max-w-5xl space-y-5 px-4 py-8 sm:px-6">
        <Skeleton className="h-28 w-full rounded-[var(--radius-xl)]" />
        <Skeleton className="h-12 w-full rounded-[var(--radius-lg)]" />
        <Skeleton className="h-44 w-full rounded-[var(--radius-xl)]" />
      </main>
    );
  }

  if (!restaurant) {
    return (
      <main className="mx-auto max-w-xl px-4 py-12">
        <ErrorState
          title="Owner order board unavailable"
          message={error || "No approved restaurant found for your account."}
          action={
            <Link href="/owner" className={buttonVariants({ variant: "outline" })}>
              Back to Owner Dashboard
            </Link>
          }
        />
      </main>
    );
  }

  return (
    <main className="mx-auto max-w-5xl space-y-6 px-4 py-6 sm:px-6 sm:py-8">
      <Card>
        <CardContent className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="space-y-1">
            <Link
              href="/owner"
              className="inline-flex min-h-[36px] items-center gap-1.5 text-sm font-medium text-[var(--muted)] hover:text-[var(--foreground)]"
            >
              <ArrowLeft className="h-4 w-4" aria-hidden="true" />
              Back to Restaurant Settings
            </Link>
            <h1 className="text-2xl font-bold text-[var(--foreground)]">
              {restaurant.name} — Live Order Board
            </h1>
            <p className="text-sm text-[var(--muted)]">
              Paid orders auto-refresh every 10 seconds while this tab is visible.
              {lastUpdatedIso && (
                <span className="ml-2 font-medium text-[var(--foreground)]">
                  Last updated: {formatLocalDateTime(lastUpdatedIso, mounted)}
                </span>
              )}
            </p>
          </div>
          <Button
            variant="outline"
            onClick={() => void loadOrders(restaurant.id, statusFilter, false)}
            disabled={refreshing}
          >
            <RefreshCw
              className={`h-4 w-4 ${refreshing ? "animate-spin" : ""}`}
              aria-hidden="true"
            />
            Refresh
          </Button>
        </CardContent>
      </Card>

      <div role="group" aria-label="Filter orders by status" className="flex flex-wrap gap-2">
        {STATUS_FILTERS.map((f) => {
          const active = statusFilter === f.value;
          return (
            <Button
              key={f.value || "ALL"}
              variant={active ? "primary" : "outline"}
              size="sm"
              aria-pressed={active}
              onClick={() => setStatusFilter(f.value)}
            >
              {f.label}
            </Button>
          );
        })}
      </div>

      {error && (
        <div
          role="alert"
          className="flex items-center gap-2 rounded-[var(--radius-lg)] bg-[var(--danger-soft)] px-4 py-3 text-sm font-medium text-[var(--danger-soft-text)]"
        >
          <AlertCircle className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{error}</span>
        </div>
      )}

      {orders.length === 0 ? (
        <EmptyState
          icon={<Package className="h-6 w-6" aria-hidden="true" />}
          title="No orders in this view"
          description="Paid customer orders will appear here automatically."
        />
      ) : (
        <div className="space-y-4">
          {orders.map((order) => {
            const isBusy = busyOrderId === order.id;
            const statusMeta = getOrderStatusMeta(order.status);
            const isHighlighted =
              order.status === "PAID" && highlightedOrderIds.includes(order.id);

            return (
              <Card
                key={order.id}
                data-testid={`owner-order-${order.id}`}
                className={
                  isHighlighted
                    ? "border-[var(--accent)] ring-2 ring-[var(--accent)]/25"
                    : undefined
                }
              >
                <CardContent className="space-y-4">
                  <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
                    <div className="space-y-1.5">
                      <div className="flex flex-wrap items-center gap-2">
                        <Badge variant={statusMeta.tone}>{order.status}</Badge>
                        {isHighlighted && (
                          <Badge variant="accent">
                            <Sparkles className="h-3 w-3" aria-hidden="true" />
                            New
                          </Badge>
                        )}
                        <span className="font-mono text-xs text-[var(--muted)]">
                          #{order.id.slice(0, 8)}
                        </span>
                        <span className="inline-flex items-center gap-1 text-xs text-[var(--muted)]">
                          <Clock className="h-3.5 w-3.5" aria-hidden="true" />
                          Paid {formatLocalDateTime(order.paidAt || order.createdAt, mounted)}
                        </span>
                      </div>

                      <h2 className="text-base font-semibold text-[var(--foreground)]">
                        Customer: {order.customerFirstName}
                      </h2>
                      <p className="text-sm text-[var(--muted)]">{order.deliveryAddress}</p>

                      {(order.status === "READY" ||
                        order.status === "OUT_FOR_DELIVERY" ||
                        order.status === "DELIVERED") && (
                        <div className="pt-1">
                          {order.driverAssigned ? (
                            <Badge variant="info">
                              Driver assigned: {order.driverFirstName || "Driver"} (
                              {order.deliveryStatus || "ASSIGNED"})
                            </Badge>
                          ) : (
                            <Badge variant="warning">Waiting for driver</Badge>
                          )}
                        </div>
                      )}

                      {order.rejectionReason && (
                        <p className="text-sm font-medium text-[var(--danger-soft-text)]">
                          Rejection reason: {order.rejectionReason}
                        </p>
                      )}
                    </div>

                    <div className="text-left sm:text-right">
                      <p className="text-2xl font-bold text-[var(--foreground)]">
                        {formatINR(order.totalAmountInCents)}
                      </p>
                      <p className="text-xs text-[var(--muted)]">
                        {order.items.length} line{order.items.length === 1 ? "" : "s"}
                      </p>
                    </div>
                  </div>

                  <ul className="divide-y divide-[var(--border-subtle)] rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] px-4 py-2 text-sm">
                    {order.items.map((item, idx) => (
                      <li key={idx} className="flex items-center justify-between py-1.5">
                        <span className="text-[var(--foreground)]">
                          <span className="font-semibold">{item.quantity}x</span> {item.name}
                        </span>
                        <span className="text-[var(--muted)]">
                          {formatINR(item.priceInCents * item.quantity)}
                        </span>
                      </li>
                    ))}
                  </ul>

                  <div className="flex flex-wrap items-center gap-2">
                    {order.status === "PAID" && (
                      <>
                        <Button
                          variant="primary"
                          isLoading={isBusy}
                          onClick={() =>
                            void handleTransition(
                              order.id,
                              acceptOwnerOrder,
                              `Accepted order #${order.id.slice(0, 8)}`,
                            )
                          }
                        >
                          <Check className="h-4 w-4" aria-hidden="true" />
                          Accept Order
                        </Button>
                        <Button
                          variant="outline"
                          disabled={isBusy}
                          onClick={() => {
                            setRejectTarget(order);
                            setRejectReason("");
                            setRejectError(null);
                          }}
                          className="border-[var(--danger)] text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
                        >
                          <X className="h-4 w-4" aria-hidden="true" />
                          Reject Order
                        </Button>
                      </>
                    )}

                    {order.status === "ACCEPTED" && (
                      <Button
                        variant="primary"
                        isLoading={isBusy}
                        onClick={() =>
                          void handleTransition(
                            order.id,
                            markOwnerOrderPreparing,
                            `Order #${order.id.slice(0, 8)} is preparing`,
                          )
                        }
                      >
                        <ChefHat className="h-4 w-4" aria-hidden="true" />
                        Start Preparing
                      </Button>
                    )}

                    {order.status === "PREPARING" && (
                      <Button
                        variant="primary"
                        isLoading={isBusy}
                        onClick={() =>
                          void handleTransition(
                            order.id,
                            markOwnerOrderReady,
                            `Order #${order.id.slice(0, 8)} marked ready`,
                          )
                        }
                      >
                        <Package className="h-4 w-4" aria-hidden="true" />
                        Mark Ready
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      <Dialog
        open={Boolean(rejectTarget)}
        onClose={() => {
          if (!busyOrderId) {
            setRejectTarget(null);
            setRejectReason("");
            setRejectError(null);
          }
        }}
        title={
          rejectTarget ? `Reject order #${rejectTarget.id.slice(0, 8)}?` : "Reject order"
        }
        description="The reason is shown to the customer and a full refund is initiated."
      >
        <form onSubmit={(e) => void handleConfirmReject(e)} className="space-y-4">
          <Textarea
            id="owner-reject-reason"
            label="Rejection reason"
            maxLength={MAX_REJECT_REASON_LENGTH}
            value={rejectReason}
            onChange={(e) => {
              setRejectReason(e.target.value);
              if (rejectError) setRejectError(null);
            }}
            placeholder="e.g., Main ingredient sold out for tonight"
            error={rejectError ?? undefined}
            helperText={`${rejectReason.length}/${MAX_REJECT_REASON_LENGTH} characters`}
          />
          <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
            <Button
              type="button"
              variant="outline"
              disabled={Boolean(busyOrderId)}
              onClick={() => {
                setRejectTarget(null);
                setRejectReason("");
                setRejectError(null);
              }}
            >
              Cancel
            </Button>
            <Button type="submit" variant="danger" isLoading={Boolean(busyOrderId)}>
              Confirm Reject
            </Button>
          </div>
        </form>
      </Dialog>
    </main>
  );
}
