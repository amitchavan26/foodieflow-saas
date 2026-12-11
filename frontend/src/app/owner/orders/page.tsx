"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  ArrowLeft,
  Check,
  ChefHat,
  Clock,
  Loader2,
  Package,
  RefreshCw,
  X,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import {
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

const STATUS_FILTERS: { value: string; label: string }[] = [
  { value: "", label: "All Paid & Active" },
  { value: "PAID", label: "New (Paid)" },
  { value: "ACCEPTED", label: "Accepted" },
  { value: "PREPARING", label: "Preparing" },
  { value: "READY", label: "Ready" },
  { value: "CANCELLED", label: "Cancelled" },
];

function badgeClass(status: string): string {
  switch (status) {
    case "PAID":
      return "bg-blue-50 text-blue-700 border-blue-200";
    case "ACCEPTED":
      return "bg-indigo-50 text-indigo-700 border-indigo-200";
    case "PREPARING":
      return "bg-orange-50 text-orange-700 border-orange-200";
    case "READY":
      return "bg-teal-50 text-teal-700 border-teal-200";
    case "OUT_FOR_DELIVERY":
      return "bg-purple-50 text-purple-700 border-purple-200";
    case "DELIVERED":
      return "bg-green-50 text-green-700 border-green-200";
    case "CANCELLED":
      return "bg-red-50 text-red-700 border-red-200";
    default:
      return "bg-gray-100 text-gray-700 border-gray-200";
  }
}

function formatTime(iso: string | null): string {
  if (!iso) return "—";
  return new Date(iso).toLocaleString("en-IN", {
    day: "numeric",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export default function OwnerOrdersPage() {
  const router = useRouter();
  const [restaurant, setRestaurant] = useState<OwnerRestaurant | null>(null);
  const [orders, setOrders] = useState<OwnerOrder[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>("");
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busyOrderId, setBusyOrderId] = useState<string | null>(null);

  const [rejectingOrderId, setRejectingOrderId] = useState<string | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [rejectError, setRejectError] = useState<string | null>(null);

  const loadOrders = useCallback(
    async (restId: string, filter: string, silent = false) => {
      if (!silent) {
        setRefreshing(true);
      }
      try {
        const page = await fetchOwnerOrders(restId, filter || undefined, 0, 50);
        setOrders(page.content);
        setError(null);
      } catch (err) {
        setError(err instanceof Error ? err.message : "Failed to load orders");
      } finally {
        if (!silent) {
          setRefreshing(false);
        }
      }
    },
    [],
  );

  useEffect(() => {
    const token = getToken();
    if (!token) {
      router.push("/login");
      return;
    }

    let cancelled = false;
    fetchOwnerRestaurant()
      .then(async (rest) => {
        if (cancelled) return;
        setRestaurant(rest);
        await loadOrders(rest.id, statusFilter, false);
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load owner orders");
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [router, loadOrders, statusFilter]);

  useEffect(() => {
    if (!restaurant) return;
    const intervalId = setInterval(() => {
      void loadOrders(restaurant.id, statusFilter, true);
    }, 10_000);
    return () => clearInterval(intervalId);
  }, [restaurant, statusFilter, loadOrders]);

  const handleTransition = async (
    orderId: string,
    action: (restId: string, id: string) => Promise<OwnerOrder>,
  ) => {
    if (!restaurant) return;
    setError(null);
    setBusyOrderId(orderId);
    try {
      const updated = await action(restaurant.id, orderId);
      setOrders((prev) => prev.map((o) => (o.id === orderId ? updated : o)));
      if (statusFilter) {
        await loadOrders(restaurant.id, statusFilter, true);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to update order");
      await loadOrders(restaurant.id, statusFilter, true);
    } finally {
      setBusyOrderId(null);
    }
  };

  const handleConfirmReject = async (orderId: string) => {
    if (!restaurant) return;
    const trimmed = rejectReason.trim();
    if (!trimmed) {
      setRejectError("Please provide a rejection reason (max 300 characters).");
      return;
    }
    if (trimmed.length > 300) {
      setRejectError("Rejection reason must be 300 characters or fewer.");
      return;
    }

    setRejectError(null);
    setError(null);
    setBusyOrderId(orderId);
    try {
      const updated = await rejectOwnerOrder(restaurant.id, orderId, trimmed);
      setOrders((prev) => prev.map((o) => (o.id === orderId ? updated : o)));
      setRejectingOrderId(null);
      setRejectReason("");
      if (statusFilter) {
        await loadOrders(restaurant.id, statusFilter, true);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to reject order");
    } finally {
      setBusyOrderId(null);
    }
  };

  if (loading) {
    return (
      <main className="min-h-screen bg-gray-50 p-8 flex items-center justify-center">
        <Loader2 className="h-8 w-8 animate-spin text-orange-600" />
      </main>
    );
  }

  if (!restaurant) {
    return (
      <main className="min-h-screen bg-gray-50 p-8">
        <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 text-center shadow-sm">
          <p className="text-gray-700">{error || "No approved restaurant found for your account."}</p>
        </div>
      </main>
    );
  }

  return (
    <main className="min-h-screen bg-gray-50 px-4 py-8 sm:px-6">
      <div className="mx-auto max-w-5xl space-y-6">
        <div className="flex flex-col gap-4 rounded-xl border bg-white p-6 shadow-sm sm:flex-row sm:items-center sm:justify-between">
          <div>
            <Link
              href="/owner"
              className="mb-2 inline-flex items-center gap-1 text-sm font-medium text-gray-600 hover:text-gray-900"
            >
              <ArrowLeft className="h-4 w-4" />
              Back to Restaurant Settings
            </Link>
            <h1 className="text-2xl font-bold text-gray-900">
              {restaurant.name} — Live Order Board
            </h1>
            <p className="mt-1 text-sm text-gray-500">
              Showing paid orders only. Auto-refreshes every 10 seconds.
            </p>
          </div>
          <Button
            variant="outline"
            onClick={() => loadOrders(restaurant.id, statusFilter, false)}
            disabled={refreshing}
          >
            <RefreshCw className={`mr-2 h-4 w-4 ${refreshing ? "animate-spin" : ""}`} />
            Refresh
          </Button>
        </div>

        <div className="flex flex-wrap gap-2">
          {STATUS_FILTERS.map((f) => {
            const active = statusFilter === f.value;
            return (
              <button
                key={f.value || "ALL"}
                type="button"
                onClick={() => setStatusFilter(f.value)}
                className={`rounded-full border px-4 py-1.5 text-sm font-medium transition ${
                  active
                    ? "border-orange-600 bg-orange-600 text-white"
                    : "border-gray-300 bg-white text-gray-700 hover:bg-gray-50"
                }`}
              >
                {f.label}
              </button>
            );
          })}
        </div>

        {error && (
          <div className="flex items-center gap-2 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-700">
            <AlertCircle className="h-4 w-4 flex-shrink-0" />
            <span>{error}</span>
          </div>
        )}

        {orders.length === 0 ? (
          <div className="rounded-xl border bg-white p-12 text-center shadow-sm">
            <Package className="mx-auto mb-3 h-10 w-10 text-gray-400" />
            <h2 className="text-lg font-semibold text-gray-900">No orders in this view</h2>
            <p className="mt-1 text-sm text-gray-500">
              Paid customer orders will appear here automatically.
            </p>
          </div>
        ) : (
          <div className="space-y-4">
            {orders.map((order) => {
              const isBusy = busyOrderId === order.id;
              const isRejecting = rejectingOrderId === order.id;

              return (
                <article
                  key={order.id}
                  className="rounded-xl border border-gray-200 bg-white p-6 shadow-sm"
                >
                  <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
                    <div className="space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span
                          className={`inline-flex items-center rounded-full border px-3 py-0.5 text-xs font-semibold ${badgeClass(order.status)}`}
                        >
                          {order.status}
                        </span>
                        <span className="font-mono text-xs text-gray-500">
                          #{order.id.slice(0, 8)}
                        </span>
                        <span className="inline-flex items-center gap-1 text-xs text-gray-500">
                          <Clock className="h-3.5 w-3.5" />
                          Paid {formatTime(order.paidAt || order.createdAt)}
                        </span>
                      </div>
                      <p className="text-base font-semibold text-gray-900">
                        Customer: {order.customerFirstName}
                      </p>
                      <p className="text-sm text-gray-600">{order.deliveryAddress}</p>
                      {(order.status === "READY" ||
                        order.status === "OUT_FOR_DELIVERY" ||
                        order.status === "DELIVERED") && (
                        <p className="mt-1 text-xs font-medium">
                          {order.driverAssigned ? (
                            <span className="inline-flex items-center rounded-full border border-teal-200 bg-teal-50 px-2.5 py-0.5 text-teal-800">
                              Driver assigned: {order.driverFirstName || "Driver"} (
                              {order.deliveryStatus || "ASSIGNED"})
                            </span>
                          ) : (
                            <span className="inline-flex items-center rounded-full border border-amber-200 bg-amber-50 px-2.5 py-0.5 text-amber-800">
                              Waiting for driver
                            </span>
                          )}
                        </p>
                      )}
                      {order.rejectionReason && (
                        <p className="mt-1 text-sm text-red-700">
                          Rejection reason: {order.rejectionReason}
                        </p>
                      )}
                    </div>

                    <div className="text-left sm:text-right">
                      <p className="text-2xl font-bold text-gray-900">
                        ₹{(order.totalAmountInCents / 100).toFixed(2)}
                      </p>
                      <p className="text-xs text-gray-500">
                        {order.items.length} line{order.items.length === 1 ? "" : "s"}
                      </p>
                    </div>
                  </div>

                  <ul className="mt-4 divide-y divide-gray-100 rounded-lg border border-gray-100 bg-gray-50 px-4 py-2 text-sm">
                    {order.items.map((item, idx) => (
                      <li key={idx} className="flex items-center justify-between py-1.5">
                        <span className="text-gray-800">
                          <span className="font-semibold">{item.quantity}x</span> {item.name}
                        </span>
                        <span className="text-gray-600">
                          ₹{((item.priceInCents * item.quantity) / 100).toFixed(2)}
                        </span>
                      </li>
                    ))}
                  </ul>

                  <div className="mt-4 flex flex-wrap items-center gap-2">
                    {order.status === "PAID" && (
                      <>
                        <Button
                          onClick={() => handleTransition(order.id, acceptOwnerOrder)}
                          disabled={isBusy}
                        >
                          <Check className="mr-1.5 h-4 w-4" />
                          Accept Order
                        </Button>
                        <Button
                          variant="outline"
                          onClick={() => {
                            setRejectingOrderId(isRejecting ? null : order.id);
                            setRejectReason("");
                            setRejectError(null);
                          }}
                          disabled={isBusy}
                          className="border-red-300 text-red-700 hover:bg-red-50"
                        >
                          <X className="mr-1.5 h-4 w-4" />
                          Reject Order
                        </Button>
                      </>
                    )}

                    {order.status === "ACCEPTED" && (
                      <Button
                        onClick={() => handleTransition(order.id, markOwnerOrderPreparing)}
                        disabled={isBusy}
                      >
                        <ChefHat className="mr-1.5 h-4 w-4" />
                        Start Preparing
                      </Button>
                    )}

                    {order.status === "PREPARING" && (
                      <Button
                        onClick={() => handleTransition(order.id, markOwnerOrderReady)}
                        disabled={isBusy}
                      >
                        <Package className="mr-1.5 h-4 w-4" />
                        Mark Ready
                      </Button>
                    )}
                  </div>

                  {isRejecting && order.status === "PAID" && (
                    <div className="mt-4 rounded-lg border border-red-200 bg-red-50 p-4 space-y-3">
                      <label className="block text-sm font-medium text-red-900">
                        Reason for rejection (sent to customer; refund will be initiated)
                      </label>
                      <textarea
                        rows={2}
                        maxLength={300}
                        value={rejectReason}
                        onChange={(e) => setRejectReason(e.target.value)}
                        placeholder="e.g., Main ingredient sold out for tonight"
                        className="w-full rounded-md border border-red-300 bg-white px-3 py-2 text-sm text-gray-900"
                      />
                      {rejectError && (
                        <p className="text-xs font-medium text-red-700">{rejectError}</p>
                      )}
                      <div className="flex items-center gap-2">
                        <Button
                          onClick={() => handleConfirmReject(order.id)}
                          disabled={isBusy}
                          className="bg-red-600 text-white hover:bg-red-700"
                        >
                          Confirm Reject
                        </Button>
                        <Button
                          variant="outline"
                          onClick={() => {
                            setRejectingOrderId(null);
                            setRejectReason("");
                            setRejectError(null);
                          }}
                          disabled={isBusy}
                        >
                          Cancel
                        </Button>
                      </div>
                    </div>
                  )}
                </article>
              );
            })}
          </div>
        )}
      </div>
    </main>
  );
}
