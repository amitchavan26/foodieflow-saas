"use client";

import { Suspense, useEffect, useState, useRef } from "react";
import { useParams, useRouter } from "next/navigation";
import {
  CheckCircle,
  Clock,
  Bike,
  ChefHat,
  Loader2,
  AlertCircle,
  RefreshCw,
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

const STATUS_STEPS = [
  { status: "PENDING_PAYMENT", label: "Waiting for payment", icon: Clock },
  { status: "PAID", label: "Payment confirmed", icon: CheckCircle },
  { status: "ACCEPTED", label: "Restaurant accepted", icon: CheckCircle },
  { status: "PREPARING", label: "Preparing your food", icon: ChefHat },
  { status: "READY", label: "Ready for pickup", icon: ChefHat },
  { status: "OUT_FOR_DELIVERY", label: "Out for delivery", icon: Bike },
  { status: "DELIVERED", label: "Delivered", icon: CheckCircle },
];

// Reconnection settings
const MAX_RECONNECT_ATTEMPTS = 5;
const BASE_RECONNECT_DELAY_MS = 1000;

export default function TrackOrderPage() {
  return (
    <Suspense
      fallback={
        <main className="min-h-screen bg-gray-50 p-6 flex items-center justify-center">
          <Loader2 className="h-8 w-8 animate-spin text-orange-600" />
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
  const orderId = params.id as string;

  const [order, setOrder] = useState<OrderHistory | null>(null);
  const [delivery, setDelivery] = useState<CustomerDeliveryInfo | null>(null);
  const [currentStatus, setCurrentStatus] = useState("PENDING_PAYMENT");
  const [statusMessage, setStatusMessage] = useState("Loading order...");
  const [error, setError] = useState("");
  const [cancelling, setCancelling] = useState(false);
  const [isReconnecting, setIsReconnecting] = useState(false);
  const [reconnectTick, setReconnectTick] = useState(0);

  const readerRef = useRef<ReadableStreamDefaultReader<Uint8Array> | null>(null);
  const reconnectAttemptsRef = useRef(0);
  const reconnectTimeoutRef = useRef<NodeJS.Timeout | null>(null);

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
        setIsReconnecting(true);
        setStatusMessage(`Reconnecting... (${nextAttempt}/${MAX_RECONNECT_ATTEMPTS})`);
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
        setIsReconnecting(false);
        setStatusMessage("Live updates paused. Refresh to reconnect.");
        setError("Connection lost. Please refresh to reconnect.");
      }
    };

    const connect = async () => {
      if (cancelled) return;
      try {
        const fetched = await fetchOrder(orderId);
        if (cancelled) return;
        setOrder(fetched);
        setCurrentStatus(fetched.status);
        void fetchOrderDelivery(orderId)
          .then((d) => {
            if (!cancelled) {
              setDelivery(d);
              if (fetched.status === "READY" && d.assigned) {
                setStatusMessage((prev) =>
                  prev.toLowerCase().includes("assign") || prev === "Waiting for live updates..."
                    ? `${d.driverFirstName || "Your driver"} has been assigned and is heading to the restaurant.`
                    : prev,
                );
              }
            }
          })
          .catch(() => {});
        setStatusMessage(
          fetched.status === "CANCELLED"
            ? fetched.rejectionReason
              ? `Order cancelled: ${fetched.rejectionReason}`
              : "This order was cancelled."
            : "Waiting for live updates...",
        );
        setError("");
        reconnectAttemptsRef.current = 0;
        setIsReconnecting(false);
      } catch (err) {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load order");
        }
        return;
      }

      const trackUrl = `/api/orders/${orderId}/track`;
      try {
        const response = await fetch(trackUrl, {
          headers: {
            Authorization: `Bearer ${token}`,
          },
        });

        if (!response.ok || !response.body) {
          throw new Error("Failed to establish SSE connection");
        }

        readerRef.current = response.body.getReader();
        const decoder = new TextDecoder();
        let buffer = "";

        while (!cancelled) {
          const { done, value } = await readerRef.current.read();
          if (done) break;

          buffer += decoder.decode(value, { stream: true });
          const lines = buffer.split("\n");
          buffer = lines.pop() || "";

          for (const line of lines) {
            if (line.startsWith("event:")) {
              continue;
            }
            if (line.startsWith("data:")) {
              try {
                const data = JSON.parse(line.slice(5).trim());
                if (data.status) {
                  setCurrentStatus(data.status);
                  if (data.status === "CANCELLED") {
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
                if (data.message) setStatusMessage(data.message);
                reconnectAttemptsRef.current = 0;
              } catch {
                // Ignore parse errors
              }
            }
          }
        }
      } catch {
        if (!cancelled) {
          scheduleReconnect();
        }
      }
    };
    connect();

    return () => {
      cancelled = true;
      if (readerRef.current) {
        readerRef.current.cancel().catch(() => {});
      }
      if (reconnectTimeoutRef.current) {
        clearTimeout(reconnectTimeoutRef.current);
      }
    };
  }, [orderId, router, reconnectTick]);

  const getStatusIndex = (status: string) => {
    if (status === "PENDING_ACCEPTANCE") {
      return STATUS_STEPS.findIndex((s) => s.status === "PAID");
    }
    return STATUS_STEPS.findIndex((s) => s.status === status);
  };
  const currentIndex = getStatusIndex(currentStatus);
  const isCancelled = currentStatus === "CANCELLED";
  const isTerminal = isCancelled || currentStatus === "DELIVERED";
  const canCancel =
    currentStatus === "PENDING_PAYMENT" || currentStatus === "PAID";

  const handleCancelOrder = async () => {
    setError("");
    setCancelling(true);
    try {
      const updated = await cancelMyOrder(orderId);
      setOrder(updated);
      setCurrentStatus(updated.status);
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

  return (
    <main className="min-h-screen bg-gray-50 p-6">
      <div className="mx-auto max-w-2xl">
        <button
          onClick={() => router.push("/profile/orders")}
          className="mb-6 text-sm text-gray-600 hover:text-gray-900"
        >
          ← Back to orders
        </button>

        <div className="rounded-xl bg-white p-8 shadow-sm">
          <div className="mb-6 flex flex-wrap items-start justify-between gap-4">
            <div>
              <h1 className="mb-2 text-2xl font-bold text-gray-900">
                Order Tracking
              </h1>
              <p className="text-sm text-gray-500">Order ID: {orderId}</p>
            </div>
            {canCancel && (
              <button
                type="button"
                onClick={handleCancelOrder}
                disabled={cancelling}
                className="rounded-md border border-red-300 bg-white px-4 py-2 text-sm font-medium text-red-700 hover:bg-red-50 disabled:opacity-50"
              >
                {cancelling ? "Cancelling..." : "Cancel Order"}
              </button>
            )}
          </div>

          {error && (
            <div className="mb-4 flex items-center rounded-md bg-red-50 p-4 text-red-700">
              <AlertCircle className="mr-2 h-5 w-5" />
              {error}
            </div>
          )}

          {isCancelled ? (
            <div className="space-y-4 rounded-lg border border-red-200 bg-red-50 p-5 text-red-800">
              <div className="flex items-center gap-2 font-semibold">
                <XCircle className="h-5 w-5" />
                <span>Order Cancelled</span>
              </div>
              <p className="text-sm">{statusMessage}</p>
              {order?.rejectionReason && (
                <p className="text-sm font-medium">
                  Reason: {order.rejectionReason}
                </p>
              )}
              {order?.paidAt && (
                <p className="text-xs text-red-700">
                  Your payment refund has been recorded and queued.
                </p>
              )}
            </div>
          ) : (
            <div className="space-y-8">
              <div className="flex items-center gap-3 rounded-lg bg-orange-50 p-4 text-orange-800">
                <Loader2
                  className={`h-5 w-5 ${isTerminal || currentIndex >= STATUS_STEPS.length - 1 ? "hidden" : "animate-spin"}`}
                />
                <span className="font-medium">{statusMessage}</span>
                {isReconnecting && <RefreshCw className="h-4 w-4 animate-spin" />}
              </div>

              {(currentStatus === "READY" ||
                currentStatus === "OUT_FOR_DELIVERY" ||
                currentStatus === "DELIVERED") && (
                <div className="rounded-lg border border-gray-200 bg-gray-50 p-4 text-sm text-gray-800 space-y-1">
                  {delivery?.assigned ? (
                    <>
                      <p className="font-semibold text-gray-900">
                        Delivery Partner: {delivery.driverFirstName}
                        {delivery.vehicleType ? ` · ${delivery.vehicleType}` : ""}
                      </p>
                      <p className="text-gray-600">
                        Delivery status:{" "}
                        <span className="font-medium">{delivery.deliveryStatus}</span>
                      </p>
                      {currentStatus === "OUT_FOR_DELIVERY" &&
                        delivery.coarseLatitude != null &&
                        delivery.coarseLongitude != null && (
                          <p className="font-mono text-xs text-gray-600">
                            Approx. driver location:{" "}
                            {delivery.coarseLatitude.toFixed(3)},{" "}
                            {delivery.coarseLongitude.toFixed(3)}
                          </p>
                        )}
                    </>
                  ) : (
                    <p className="text-gray-600">
                      Searching for nearest available delivery driver...
                    </p>
                  )}
                </div>
              )}

            <div className="relative">
              {STATUS_STEPS.map((step, index) => {
                const Icon = step.icon;
                const isActive = index <= currentIndex;
                const isCurrent = index === currentIndex;
                return (
                  <div
                    key={step.status}
                    className="relative flex items-start pb-8 last:pb-0"
                  >
                    {index < STATUS_STEPS.length - 1 && (
                      <div
                        className={`absolute left-[15px] top-8 h-full w-0.5 ${isActive ? "bg-orange-500" : "bg-gray-200"}`}
                      />
                    )}
                    <div
                      className={`relative z-10 flex h-8 w-8 items-center justify-center rounded-full border-2 ${
                        isActive
                          ? "border-orange-500 bg-orange-500 text-white"
                          : "border-gray-300 bg-white text-gray-400"
                      }`}
                    >
                      <Icon className="h-4 w-4" />
                    </div>

                    <div className="ml-4 flex-1 pt-1">
                      <p
                        className={`font-semibold ${isActive ? "text-gray-900" : "text-gray-400"}`}
                      >
                        {step.label}
                      </p>
                      {isCurrent && (
                        <p className="mt-1 text-sm text-orange-600">
                          {statusMessage}
                        </p>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
          )}
        </div>
      </div>
    </main>
  );
}
