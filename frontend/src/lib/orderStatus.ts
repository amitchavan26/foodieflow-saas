export type OrderStatusTone =
  | "warning"
  | "info"
  | "accent"
  | "success"
  | "danger"
  | "neutral";

export type OrderStatusMeta = {
  code: string;
  label: string;
  description: string;
  tone: OrderStatusTone;
};

export const ORDER_STATUS_META: Record<string, OrderStatusMeta> = {
  PENDING_PAYMENT: {
    code: "PENDING_PAYMENT",
    label: "Pending Payment",
    description: "Waiting for Razorpay payment confirmation.",
    tone: "warning",
  },
  PAID: {
    code: "PAID",
    label: "Payment Confirmed",
    description: "Paid and sent to the restaurant for confirmation.",
    tone: "info",
  },
  PENDING_ACCEPTANCE: {
    code: "PENDING_ACCEPTANCE",
    label: "Awaiting Restaurant",
    description: "Waiting for the restaurant to accept your order.",
    tone: "warning",
  },
  ACCEPTED: {
    code: "ACCEPTED",
    label: "Accepted",
    description: "Restaurant has accepted your order.",
    tone: "info",
  },
  PREPARING: {
    code: "PREPARING",
    label: "Preparing",
    description: "Kitchen is freshly preparing your items.",
    tone: "accent",
  },
  READY: {
    code: "READY",
    label: "Ready for Pickup",
    description: "Food is packed and ready for your delivery partner.",
    tone: "info",
  },
  OUT_FOR_DELIVERY: {
    code: "OUT_FOR_DELIVERY",
    label: "Out for Delivery",
    description: "Your delivery partner is on the way.",
    tone: "accent",
  },
  DELIVERED: {
    code: "DELIVERED",
    label: "Delivered",
    description: "Delivered to your address.",
    tone: "success",
  },
  CANCELLED: {
    code: "CANCELLED",
    label: "Cancelled",
    description: "This order was cancelled.",
    tone: "danger",
  },
};

export function getOrderStatusMeta(status: string): OrderStatusMeta {
  return (
    ORDER_STATUS_META[status] ?? {
      code: status || "UNKNOWN",
      label: status || "Unknown",
      description: "Current status unavailable.",
      tone: "neutral",
    }
  );
}

export function isCancellableOrderStatus(status: string): boolean {
  return status === "PENDING_PAYMENT" || status === "PAID";
}

export const ORDER_TIMELINE_STEPS = [
  { status: "PENDING_PAYMENT", label: "Order placed" },
  { status: "PAID", label: "Payment confirmed" },
  { status: "ACCEPTED", label: "Restaurant accepted" },
  { status: "PREPARING", label: "Preparing your food" },
  { status: "READY", label: "Ready for pickup" },
  { status: "OUT_FOR_DELIVERY", label: "Out for delivery" },
  { status: "DELIVERED", label: "Delivered" },
] as const;

export function getOrderTimelineIndex(status: string): number {
  if (status === "PENDING_ACCEPTANCE") {
    return ORDER_TIMELINE_STEPS.findIndex((s) => s.status === "PAID");
  }
  return ORDER_TIMELINE_STEPS.findIndex((s) => s.status === status);
}
