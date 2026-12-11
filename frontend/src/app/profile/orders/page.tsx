"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  Package,
  Clock,
  ChefHat,
  Bike,
  CheckCircle,
  AlertCircle,
  Loader2,
  ChevronDown,
  ChevronUp,
  MapPin,
  Calendar,
  ChevronLeft,
  ChevronRight,
  type LucideIcon,
} from "lucide-react";
import {
  fetchMyOrders,
  type OrderHistory,
  type PaginatedOrdersResponse,
} from "@/lib/api";
import { getToken, removeToken } from "@/lib/auth";

type StatusStyle = {
  label: string;
  color: string;
  icon: LucideIcon;
  bgColor: string;
};

const STATUS_CONFIG: Record<string, StatusStyle> = {
  PENDING_PAYMENT: {
    label: "Pending Payment",
    color: "text-yellow-700",
    icon: Clock,
    bgColor: "bg-yellow-50 border-yellow-200",
  },
  PAID: {
    label: "Payment Confirmed",
    color: "text-blue-700",
    icon: CheckCircle,
    bgColor: "bg-blue-50 border-blue-200",
  },
  PENDING_ACCEPTANCE: {
    label: "Awaiting Restaurant",
    color: "text-amber-700",
    icon: Clock,
    bgColor: "bg-amber-50 border-amber-200",
  },
  ACCEPTED: {
    label: "Accepted",
    color: "text-indigo-700",
    icon: CheckCircle,
    bgColor: "bg-indigo-50 border-indigo-200",
  },
  PREPARING: {
    label: "Preparing",
    color: "text-orange-700",
    icon: ChefHat,
    bgColor: "bg-orange-50 border-orange-200",
  },
  READY: {
    label: "Ready for Pickup",
    color: "text-teal-700",
    icon: Package,
    bgColor: "bg-teal-50 border-teal-200",
  },
  OUT_FOR_DELIVERY: {
    label: "Out for Delivery",
    color: "text-purple-700",
    icon: Bike,
    bgColor: "bg-purple-50 border-purple-200",
  },
  DELIVERED: {
    label: "Delivered",
    color: "text-green-700",
    icon: CheckCircle,
    bgColor: "bg-green-50 border-green-200",
  },
  CANCELLED: {
    label: "Cancelled",
    color: "text-red-700",
    icon: AlertCircle,
    bgColor: "bg-red-50 border-red-200",
  },
};

function getStatusConfig(status: string): StatusStyle {
  return (
    STATUS_CONFIG[status] ?? {
      label: status || "Unknown",
      color: "text-gray-700",
      icon: Package,
      bgColor: "bg-gray-50 border-gray-200",
    }
  );
}

const PAGE_SIZE = 20;

export default function MyOrdersPage() {
  const router = useRouter();
  const [orders, setOrders] = useState<OrderHistory[]>([]);
  const [loading, setLoading] = useState(true);
  const [expandedOrder, setExpandedOrder] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [currentPage, setCurrentPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  useEffect(() => {
    if (!getToken()) {
      router.push("/login");
      return;
    }

    const loadOrders = async () => {
      try {
        const data: PaginatedOrdersResponse = await fetchMyOrders(
          currentPage,
          PAGE_SIZE,
        );
        setOrders(data.content);
        setTotalPages(data.totalPages);
        setTotalElements(data.totalElements);
      } catch (err) {
        const message =
          err instanceof Error ? err.message : "Something went wrong";
        if (
          message.toLowerCase().includes("401") ||
          message.toLowerCase().includes("unauth")
        ) {
          removeToken();
          router.push("/login");
          return;
        }
        setError(message);
      } finally {
        setLoading(false);
      }
    };

    loadOrders();
  }, [router, currentPage]);

  const totalSpent = orders.reduce((sum, order) => sum + order.totalInCents, 0);
  const completedOrders = orders.filter((o) => o.status === "DELIVERED").length;

  const formatDate = (dateString: string) => {
    const date = new Date(dateString);
    return date.toLocaleDateString("en-US", {
      month: "short",
      day: "numeric",
      year: "numeric",
      hour: "2-digit",
      minute: "2-digit",
    });
  };

  const goToPage = (page: number) => {
    if (page >= 0 && page < totalPages) {
      setCurrentPage(page);
    }
  };

  if (loading) {
    return (
      <main className="min-h-screen bg-gray-50 flex items-center justify-center">
        <Loader2 className="h-8 w-8 animate-spin text-orange-600" />
      </main>
    );
  }

  return (
    <main className="min-h-screen bg-gray-50 py-8 px-4">
      <div className="mx-auto max-w-4xl">
        {/* Header */}
        <div className="mb-8">
          <h1 className="text-3xl font-bold text-gray-900">My Orders</h1>
          <p className="mt-1 text-gray-600">
            Track and review your order history
          </p>
        </div>

        {/* Stats Cards */}
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4 mb-8">
          <div className="rounded-xl bg-white p-6 shadow-sm border border-gray-100">
            <div className="flex items-center gap-3">
              <div className="flex h-12 w-12 items-center justify-center rounded-lg bg-orange-100">
                <Package className="h-6 w-6 text-orange-600" />
              </div>
              <div>
                <p className="text-sm text-gray-600">Total Orders</p>
                <p className="text-2xl font-bold text-gray-900">
                  {totalElements}
                </p>
              </div>
            </div>
          </div>

          <div className="rounded-xl bg-white p-6 shadow-sm border border-gray-100">
            <div className="flex items-center gap-3">
              <div className="flex h-12 w-12 items-center justify-center rounded-lg bg-green-100">
                <CheckCircle className="h-6 w-6 text-green-600" />
              </div>
              <div>
                <p className="text-sm text-gray-600">Delivered</p>
                <p className="text-2xl font-bold text-gray-900">
                  {completedOrders}
                </p>
              </div>
            </div>
          </div>

          <div className="rounded-xl bg-white p-6 shadow-sm border border-gray-100">
            <div className="flex items-center gap-3">
              <div className="flex h-12 w-12 items-center justify-center rounded-lg bg-blue-100">
                <Package className="h-6 w-6 text-blue-600" />
              </div>
              <div>
                <p className="text-sm text-gray-600">Total Spent</p>
                <p className="text-2xl font-bold text-gray-900">
                  ₹{(totalSpent / 100).toFixed(2)}
                </p>
              </div>
            </div>
          </div>
        </div>

        {/* Orders List */}
        {error && (
          <div className="mb-6 flex items-center rounded-lg bg-red-50 p-4 text-red-700 border border-red-200">
            <AlertCircle className="mr-2 h-5 w-5" />
            {error}
          </div>
        )}

        {orders.length === 0 ? (
          <div className="rounded-xl bg-white p-12 text-center shadow-sm border border-gray-100">
            <Package className="mx-auto h-16 w-16 text-gray-300" />
            <h3 className="mt-4 text-lg font-semibold text-gray-900">
              No orders yet
            </h3>
            <p className="mt-2 text-gray-600">
              Start exploring restaurants and place your first order!
            </p>
            <button
              onClick={() => router.push("/")}
              className="mt-6 rounded-lg bg-orange-600 px-6 py-2 font-semibold text-white hover:bg-orange-700 transition"
            >
              Browse Restaurants
            </button>
          </div>
        ) : (
          <>
            <div className="space-y-4">
              {orders.map((order) => {
                const config = getStatusConfig(order.status);
                const StatusIcon = config.icon;
                const isExpanded = expandedOrder === order.id;

                return (
                  <div
                    key={order.id}
                    className="rounded-xl bg-white shadow-sm border border-gray-100 overflow-hidden hover:shadow-md transition"
                  >
                    {/* Order Header */}
                    <div className="p-6">
                      <div className="flex items-start justify-between gap-4">
                        <div className="flex-1">
                          <div className="flex items-center gap-3 mb-2">
                            <span
                              className={`inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-medium ${config.color} ${config.bgColor}`}
                            >
                              <StatusIcon className="h-3.5 w-3.5" />
                              {config.label}
                            </span>
                            <span className="text-xs text-gray-500 flex items-center gap-1">
                              <Calendar className="h-3 w-3" />
                              {formatDate(order.createdAt)}
                            </span>
                          </div>
                          <p className="text-sm text-gray-600 flex items-center gap-1.5">
                            <MapPin className="h-3.5 w-3.5" />
                            {order.deliveryAddress}
                          </p>
                          <p className="mt-1 text-xs text-gray-400 font-mono">
                            Order #{order.id.substring(0, 8)}
                          </p>
                          {order.rejectionReason && (
                            <p className="mt-1 text-xs font-medium text-red-700">
                              Reason: {order.rejectionReason}
                            </p>
                          )}
                          <button
                            onClick={() =>
                              router.push(`/orders/${order.id}/track`)
                            }
                            className="mt-2 text-sm font-medium text-orange-600 hover:text-orange-700"
                          >
                            Track order
                          </button>
                        </div>
                        <div className="text-right">
                          <p className="text-2xl font-bold text-gray-900">
                            ₹{(order.totalInCents / 100).toFixed(2)}
                          </p>
                          <p className="text-xs text-gray-500">
                            {order.items.length} item
                            {order.items.length !== 1 ? "s" : ""}
                          </p>
                        </div>
                      </div>

                      {/* Expandable Items */}
                      <button
                        onClick={() =>
                          setExpandedOrder(isExpanded ? null : order.id)
                        }
                        className="mt-4 flex w-full items-center justify-between rounded-lg bg-gray-50 px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-100 transition"
                      >
                        <span>View order details</span>
                        {isExpanded ? (
                          <ChevronUp className="h-4 w-4" />
                        ) : (
                          <ChevronDown className="h-4 w-4" />
                        )}
                      </button>

                      {isExpanded && (
                        <div className="mt-4 rounded-lg border border-gray-200 overflow-hidden">
                          <table className="w-full">
                            <thead className="bg-gray-50">
                              <tr>
                                <th className="px-4 py-2 text-left text-xs font-medium text-gray-500 uppercase">
                                  Item
                                </th>
                                <th className="px-4 py-2 text-center text-xs font-medium text-gray-500 uppercase">
                                  Qty
                                </th>
                                <th className="px-4 py-2 text-right text-xs font-medium text-gray-500 uppercase">
                                  Price
                                </th>
                              </tr>
                            </thead>
                            <tbody className="divide-y divide-gray-200">
                              {order.items.map((item, idx) => (
                                <tr key={idx}>
                                  <td className="px-4 py-3 text-sm text-gray-900">
                                    {item.name}
                                  </td>
                                  <td className="px-4 py-3 text-sm text-gray-600 text-center">
                                    {item.quantity}
                                  </td>
                                  <td className="px-4 py-3 text-sm text-gray-900 text-right">
                                    ₹{(item.priceInCents / 100).toFixed(2)}
                                  </td>
                                </tr>
                              ))}
                            </tbody>
                          </table>
                        </div>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>

            {/* Pagination Controls */}
            {totalPages > 1 && (
              <div className="mt-8 flex items-center justify-center gap-2">
                <button
                  onClick={() => goToPage(currentPage - 1)}
                  disabled={currentPage === 0}
                  className="flex h-10 w-10 items-center justify-center rounded-lg border border-gray-300 bg-white text-gray-600 hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed transition"
                  aria-label="Previous page"
                >
                  <ChevronLeft className="h-5 w-5" />
                </button>

                <div className="flex items-center gap-1">
                  {Array.from({ length: Math.min(totalPages, 5) }, (_, i) => {
                    let pageNum: number;
                    if (totalPages <= 5) {
                      pageNum = i;
                    } else if (currentPage <= 2) {
                      pageNum = i;
                    } else if (currentPage >= totalPages - 3) {
                      pageNum = totalPages - 5 + i;
                    } else {
                      pageNum = currentPage - 2 + i;
                    }
                    return (
                      <button
                        key={pageNum}
                        onClick={() => goToPage(pageNum)}
                        className={`flex h-10 w-10 items-center justify-center rounded-lg text-sm font-medium transition ${
                          pageNum === currentPage
                            ? "bg-orange-600 text-white"
                            : "bg-white text-gray-600 hover:bg-gray-100 border border-gray-300"
                        }`}
                      >
                        {pageNum + 1}
                      </button>
                    );
                  })}
                </div>

                <button
                  onClick={() => goToPage(currentPage + 1)}
                  disabled={currentPage === totalPages - 1}
                  className="flex h-10 w-10 items-center justify-center rounded-lg border border-gray-300 bg-white text-gray-600 hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed transition"
                  aria-label="Next page"
                >
                  <ChevronRight className="h-5 w-5" />
                </button>
              </div>
            )}

            {/* Page Info */}
            {totalPages > 0 && (
              <p className="mt-4 text-center text-sm text-gray-500">
                Showing page {currentPage + 1} of {totalPages} ({totalElements}{" "}
                total orders)
              </p>
            )}
          </>
        )}
      </div>
    </main>
  );
}
