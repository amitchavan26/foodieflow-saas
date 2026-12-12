"use client";

import { Suspense, useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import {
  ArrowLeft,
  Bike,
  CheckCircle2,
  ChefHat,
  Clock,
  Package,
  RefreshCw,
  Wifi,
  WifiOff,
  XCircle,
} from "lucide-react";
import {
  cancelMyOrder,
  fetchOrder,
  fetchOrderDelivery,
  type CustomerDeliveryInfo,
  type OrderHistory,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import { formatINR, formatLocalDateTime, useIsMounted } from "@/lib/format";
import {
  getOrderStatusMeta,
  getOrderTimelineIndex,
  isCancellableOrderStatus,
  ORDER_TIMELINE_STEPS,
} from "@/lib/orderStatus";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card, CardContent, CardHeader } from "@/components/ui/card";
import { ErrorState } from "@/components/ui/error-state";
import { Skeleton } from "@/components/ui/skeleton";

const MAX_RECONNECT_ATTEMPTS = 5;
const BASE_RECONNECT_DELAY_MS = 1000;
const FALLBACK_POLL_INTERVAL_MS = 10_000;

const STEP_ICONS: Record<string, typeof Clock> = {
  PENDING_PAYMENT: Clock,
  PAID: CheckCircle2,
  ACCEPTED: CheckCircle2,
  PREPARING: ChefHat,
  READY: Package,
  OUT_FOR_DELIVERY: Bike,
  DELIVERED: CheckCircle2,
};

type ConnectionMode = "connecting" | "live" | "reconnecting" | "polling" | "closed";

export default function TrackOrderPage() {
  return (
    <Suspense
      fallback={
        <main className="mx-auto max-w-2xl space-y-4 px-4 py-8 sm:px-6">
          <Skeleton className="h-10 w-40" />
          <Skeleton className="h-80 w-full rounded-[var(--radius-xl)]" />
        </main>
      }
    >
      <TrackOrderContent />
    </Suspense>
  );
}

function TrackOrderContent() {
  const params = useParams();
  const router = useRouter();
  const mounted = useIsMounted();
  const orderId = params.id as string;

  const [order, setOrder] = useState<OrderHistory | null>(null);
  const [delivery, setDelivery] = useState<CustomerDeliveryInfo | null>(null);
  const [currentStatus, setCurrentStatus] = useState("PENDING_PAYMENT");
  const [statusMessage, setStatusMessage] = useState("Loading order status...");
  const [connectionMode, setConnectionMode] = useState<ConnectionMode>("connecting");
  const [reconnectAttempt, setReconnectAttempt] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [cancelling, setCancelling] = useState(false);
  const [reconnectTick, setReconnectTick] = useState(0);

  const readerRef = useRef<ReadableStreamDefaultReader<Uint8Array> | null>(null);
  const reconnectAttemptsRef = useRef(0);
  const reconnectTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const refreshOrderSnapshot = useCallback(async () => {
    const fetched = await fetchOrder(orderId);
    setOrder(fetched);
    setCurrentStatus(fetched.status);

    if (fetched.status === "CANCELLED") {
      setStatusMessage(
        fetched.rejectionReason
          ? `Order cancelled: ${fetched.rejectionReason}`
          : "This order was cancelled.",
      );
    } else {
      setStatusMessage(getOrderStatusMeta(fetched.status).description);
    }

    if (
      fetched.status === "READY" ||
      fetched.status === "OUT_FOR_DELIVERY" ||
      fetched.status === "DELIVERED"
    ) {
      try {
        const d = await fetchOrderDelivery(orderId);
        setDelivery(d);
      } catch {
        // Ignore transient delivery info fetch error
      }
    }
    return fetched;
  }, [orderId]);

  useEffect(() => {
    const token = getToken();
    if (!token) {
      router.push("/login");
      return;
    }

    let cancelled = false;

    const scheduleReconnect = () => {
      if (cancelled) return;
      const nextAttempt = reconnectAttemptsRef.current + 1;
      reconnectAttemptsRef.current = nextAttempt;

      if (nextAttempt <= MAX_RECONNECT_ATTEMPTS) {
        setConnectionMode("reconnecting");
        setReconnectAttempt(nextAttempt);
        const delay = BASE_RECONNECT_DELAY_MS * Math.pow(2, nextAttempt - 1);
        reconnectTimeoutRef.current = setTimeout(() => {
          if (!cancelled) {
            if (readerRef.current) {
              readerRef.current.cancel().catch(() => {});
            }
            setReconnectTick((t) => t + 1);
          }
        }, delay);
      } else {
        setConnectionMode("polling");
      }
    };

    const connect = async () => {
      if (cancelled) return;
      try {
        const fetched = await refreshOrderSnapshot();
        if (cancelled) return;
        setLoading(false);
        setError("");
        reconnectAttemptsRef.current = 0;

        if (fetched.status === "DELIVERED" || fetched.status === "CANCELLED") {
          setConnectionMode("closed");
          return;
        }
      } catch (err) {
        if (!cancelled) {
          setLoading(false);
          setError(err instanceof Error ? err.message : "Failed to load order");
          setConnectionMode("polling");
        }
        return;
      }

      const trackUrl = `/api/orders/${orderId}/track`;
      try {
        setConnectionMode("connecting");
        const response = await fetch(trackUrl, {
          headers: {
            Authorization: `Bearer ${token}`,
          },
        });

        if (!response.ok || !response.body) {
          throw new Error("Failed to establish live update stream");
        }

        if (!cancelled) {
          setConnectionMode("live");
        }

        readerRef.current = response.body.getReader();
        const decoder = new TextDecoder();
        let buffer = "";

        while (!cancelled) {
          const { done, value } = await readerRef.current.read();
          if (done) {
            scheduleReconnect();
            break;
          }

          buffer += decoder.decode(value, { stream: true });
          const lines = buffer.split("\n");
          buffer = lines.pop() || "";

          for (const line of lines) {
            if (!line.startsWith("data:")) continue;
            try {
              const data = JSON.parse(line.slice(5).trim()) as {
                status?: string;
                message?: string;
              };
              if (data.status) {
                setCurrentStatus(data.status);
                if (data.status === "CANCELLED" || data.status === "DELIVERED") {
                  setConnectionMode("closed");
                  void fetchOrder(orderId)
                    .then((latest) => {
                      if (!cancelled) setOrder(latest);
                    })
                    .catch(() => {});
                }
                if (
                  data.status === "READY" ||
                  data.status === "OUT_FOR_DELIVERY" ||
                  data.status === "DELIVERED"
                ) {
                  void fetchOrderDelivery(orderId)
                    .then((d) => {
                      if (!cancelled) setDelivery(d);
                    })
                    .catch(() => {});
                }
              }
              if (data.message) {
                setStatusMessage(data.message);
              }
              reconnectAttemptsRef.current = 0;
              setReconnectAttempt(0);
            } catch {
              // Ignore malformed/heartbeat chunks
            }
          }
        }
      } catch {
        if (!cancelled) {
          scheduleReconnect();
        }
      }
    };

    void connect();

    return () => {
      cancelled = true;
      if (readerRef.current) {
        readerRef.current.cancel().catch(() => {});
      }
      if (reconnectTimeoutRef.current) {
        clearTimeout(reconnectTimeoutRef.current);
      }
    };
  }, [orderId, router, reconnectTick, refreshOrderSnapshot]);

  // Fallback polling when SSE exhausts retries
  useEffect(() => {
    if (connectionMode !== "polling") return;
    if (currentStatus === "DELIVERED" || currentStatus === "CANCELLED") return;

    const timer = setInterval(() => {
      void refreshOrderSnapshot().catch(() => {});
    }, FALLBACK_POLL_INTERVAL_MS);

    return () => clearInterval(timer);
  }, [connectionMode, currentStatus, refreshOrderSnapshot]);

  const currentIndex = getOrderTimelineIndex(currentStatus);
  const statusMeta = getOrderStatusMeta(currentStatus);
  const isCancelled = currentStatus === "CANCELLED";
  const isTerminal = isCancelled || currentStatus === "DELIVERED";
  const canCancel = isCancellableOrderStatus(currentStatus);

  const handleCancelOrder = async () => {
    setError("");
    setCancelling(true);
    try {
      const updated = await cancelMyOrder(orderId);
      setOrder(updated);
      setCurrentStatus(updated.status);
      setConnectionMode("closed");
      setStatusMessage(
        updated.paidAt
          ? "Order cancelled. Your refund has been initiated."
          : "Order cancelled.",
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to cancel order");
    } finally {
      setCancelling(false);
    }
  };

  if (loading) {
    return (
      <main className="mx-auto max-w-2xl space-y-4 px-4 py-8 sm:px-6">
        <Skeleton className="h-10 w-36" />
        <Skeleton className="h-96 w-full rounded-[var(--radius-xl)]" />
      </main>
    );
  }

  if (error && !order) {
    return (
      <main className="mx-auto max-w-2xl px-4 py-12">
        <ErrorState
          title="Could not load order"
          message={error}
          onRetry={() => setReconnectTick((t) => t + 1)}
          action={
            <Link
              href="/profile/orders"
              className={buttonVariants({ variant: "outline" })}
            >
              Back to orders
            </Link>
          }
        />
      </main>
    );
  }

  return (
    <main className="mx-auto max-w-2xl space-y-5 px-4 py-6 sm:px-6 sm:py-8">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Link
          href="/profile/orders"
          className="inline-flex min-h-[44px] items-center gap-1.5 text-sm font-medium text-[var(--muted)] hover:text-[var(--foreground)]"
        >
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          Back to orders
        </Link>

        {!isTerminal && (
          <div className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--muted)]">
            {connectionMode === "live" ? (
              <>
                <Wifi className="h-4 w-4 text-[var(--success-soft-text)]" aria-hidden="true" />
                <span>Live updates connected</span>
              </>
            ) : connectionMode === "reconnecting" ? (
              <>
                <RefreshCw className="h-4 w-4 animate-spin text-[var(--accent)]" aria-hidden="true" />
                <span>
                  Reconnecting ({reconnectAttempt}/{MAX_RECONNECT_ATTEMPTS})
                </span>
              </>
            ) : connectionMode === "polling" ? (
              <>
                <WifiOff className="h-4 w-4 text-[var(--warning-soft-text)]" aria-hidden="true" />
                <span>Polling every 10s</span>
                <Button
                  size="sm"
                  variant="ghost"
                  onClick={() => {
                    reconnectAttemptsRef.current = 0;
                    setReconnectTick((t) => t + 1);
                  }}
                >
                  Reconnect
                </Button>
              </>
            ) : (
              <span>Establishing live connection...</span>
            )}
          </div>
        )}
      </div>

      <Card>
        <CardHeader className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-xl font-semibold text-[var(--foreground)]">Order Tracking</h1>
              <Badge variant={statusMeta.tone}>{statusMeta.label}</Badge>
            </div>
            <p className="font-mono text-xs text-[var(--muted)]">Order #{orderId}</p>
            {order?.createdAt && (
              <p className="text-xs text-[var(--muted)]">
                Placed {formatLocalDateTime(order.createdAt, mounted)}
              </p>
            )}
          </div>

          {canCancel && (
            <Button
              variant="danger"
              size="sm"
              isLoading={cancelling}
              onClick={() => void handleCancelOrder()}
            >
              Cancel Order
            </Button>
          )}
        </CardHeader>

        <CardContent className="space-y-6">
          {error && (
            <div
              role="alert"
              className="rounded-[var(--radius-md)] bg-[var(--danger-soft)] p-3 text-sm font-medium text-[var(--danger-soft-text)]"
            >
              {error}
            </div>
          )}

          {isCancelled ? (
            <div className="space-y-2 rounded-[var(--radius-lg)] border border-[var(--danger)]/20 bg-[var(--danger-soft)] p-4 text-[var(--danger-soft-text)]">
              <div className="flex items-center gap-2 font-semibold">
                <XCircle className="h-5 w-5" aria-hidden="true" />
                <span>Order Cancelled</span>
              </div>
              <p className="text-sm">{statusMessage}</p>
              {order?.rejectionReason && (
                <p className="text-sm font-medium">Reason: {order.rejectionReason}</p>
              )}
              {order?.paidAt && (
                <p className="text-xs">
                  Your payment refund has been recorded and queued for processing.
                </p>
              )}
            </div>
          ) : (
            <>
              <div className="rounded-[var(--radius-lg)] bg-[var(--accent-soft)] p-4 text-sm font-medium text-[var(--accent-soft-text)]">
                {statusMessage}
              </div>

              {(currentStatus === "READY" ||
                currentStatus === "OUT_FOR_DELIVERY" ||
                currentStatus === "DELIVERED") && (
                <section
                  aria-label="Delivery partner details"
                  className="space-y-1.5 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] p-4 text-sm"
                >
                  {delivery?.assigned ? (
                    <>
                      <p className="font-semibold text-[var(--foreground)]">
                        Delivery Partner: {delivery.driverFirstName}
                        {delivery.vehicleType ? ` · ${delivery.vehicleType}` : ""}
                      </p>
                      <p className="text-[var(--muted)]">
                        Delivery status:{" "}
                        <span className="font-medium text-[var(--foreground)]">
                          {delivery.deliveryStatus}
                        </span>
                      </p>
                      {currentStatus === "OUT_FOR_DELIVERY" &&
                        delivery.coarseLatitude != null &&
                        delivery.coarseLongitude != null && (
                          <p className="font-mono text-xs text-[var(--muted)]">
                            Approx. driver location:{" "}
                            {delivery.coarseLatitude.toFixed(3)},{" "}
                            {delivery.coarseLongitude.toFixed(3)}
                          </p>
                        )}
                    </>
                  ) : (
                    <p className="text-[var(--muted)]">
                      Searching for nearest available delivery partner...
                    </p>
                  )}
                </section>
              )}

              <ol aria-label="Order progress" className="relative space-y-6">
                {ORDER_TIMELINE_STEPS.map((step, index) => {
                  const Icon = STEP_ICONS[step.status] ?? Clock;
                  const reached = index <= currentIndex;
                  const isCurrent = index === currentIndex;
                  return (
                    <li
                      key={step.status}
                      aria-current={isCurrent ? "step" : undefined}
                      className="relative flex items-start gap-4"
                    >
                      {index < ORDER_TIMELINE_STEPS.length - 1 && (
                        <div
                          aria-hidden="true"
                          className={`absolute top-9 left-4 h-[calc(100%-0.5rem)] w-0.5 ${
                            reached ? "bg-[var(--accent)]" : "bg-[var(--border-subtle)]"
                          }`}
                        />
                      )}
                      <div
                        className={`relative z-10 flex h-8 w-8 shrink-0 items-center justify-center rounded-full border-2 ${
                          reached
                            ? "border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-foreground)]"
                            : "border-[var(--border)] bg-[var(--surface)] text-[var(--muted)]"
                        }`}
                      >
                        <Icon className="h-4 w-4" aria-hidden="true" />
                      </div>
                      <div className="pt-1">
                        <p
                          className={`text-sm font-semibold ${
                            reached ? "text-[var(--foreground)]" : "text-[var(--muted)]"
                          }`}
                        >
                          {step.label}
                        </p>
                        {isCurrent && (
                          <p className="mt-0.5 text-xs font-medium text-[var(--accent-soft-text)]">
                            {statusMessage}
                          </p>
                        )}
                      </div>
                    </li>
                  );
                })}
              </ol>
            </>
          )}

          {order && (
            <div className="border-t border-[var(--border-subtle)] pt-4 text-sm">
              <div className="flex items-center justify-between font-semibold text-[var(--foreground)]">
                <span>Order Total</span>
                <span>{formatINR(order.totalInCents)}</span>
              </div>
              <p className="mt-1 text-xs text-[var(--muted)]">
                Deliver to: {order.deliveryAddress}
              </p>
            </div>
          )}
        </CardContent>
      </Card>
    </main>
  );
}
