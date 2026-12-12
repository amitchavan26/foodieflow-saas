import { afterEach, describe, expect, it } from "vitest";
import {
  formatDistanceMeters,
  formatINR,
  getDefaultCoordinates,
  getRestaurantInitials,
} from "@/lib/format";
import {
  getOrderStatusMeta,
  getOrderTimelineIndex,
  isCancellableOrderStatus,
} from "@/lib/orderStatus";

describe("format helpers", () => {
  const originalLat = process.env.NEXT_PUBLIC_DEFAULT_LAT;
  const originalLng = process.env.NEXT_PUBLIC_DEFAULT_LNG;

  afterEach(() => {
    if (originalLat === undefined) delete process.env.NEXT_PUBLIC_DEFAULT_LAT;
    else process.env.NEXT_PUBLIC_DEFAULT_LAT = originalLat;

    if (originalLng === undefined) delete process.env.NEXT_PUBLIC_DEFAULT_LNG;
    else process.env.NEXT_PUBLIC_DEFAULT_LNG = originalLng;
  });

  it("formats paise as INR currency", () => {
    expect(formatINR(0)).toContain("0.00");
    expect(formatINR(14950)).toContain("149.50");
    expect(formatINR(1000000)).toContain("10,000.00");
  });

  it("formats distances cleanly in meters or kilometers", () => {
    expect(formatDistanceMeters(450)).toBe("450 m");
    expect(formatDistanceMeters(1850)).toBe("1.9 km");
    expect(formatDistanceMeters(null)).toBeNull();
    expect(formatDistanceMeters(-5)).toBeNull();
  });

  it("uses Pune defaults and rejects invalid env coordinates", () => {
    delete process.env.NEXT_PUBLIC_DEFAULT_LAT;
    delete process.env.NEXT_PUBLIC_DEFAULT_LNG;
    expect(getDefaultCoordinates()).toEqual({ lat: 18.5204, lng: 73.8567 });

    process.env.NEXT_PUBLIC_DEFAULT_LAT = "19.076";
    process.env.NEXT_PUBLIC_DEFAULT_LNG = "72.8777";
    expect(getDefaultCoordinates()).toEqual({ lat: 19.076, lng: 72.8777 });

    process.env.NEXT_PUBLIC_DEFAULT_LAT = "999";
    process.env.NEXT_PUBLIC_DEFAULT_LNG = "not-a-number";
    expect(getDefaultCoordinates()).toEqual({ lat: 18.5204, lng: 73.8567 });
  });

  it("extracts initials from restaurant names", () => {
    expect(getRestaurantInitials("Pizza Paradise")).toBe("PP");
    expect(getRestaurantInitials("Spice")).toBe("SP");
    expect(getRestaurantInitials("   ")).toBe("FF");
  });
});

describe("order status helpers", () => {
  it("maps every backend OrderStatus and provides a safe unknown fallback", () => {
    const statuses = [
      "PENDING_PAYMENT",
      "PAID",
      "PENDING_ACCEPTANCE",
      "ACCEPTED",
      "PREPARING",
      "READY",
      "OUT_FOR_DELIVERY",
      "DELIVERED",
      "CANCELLED",
    ];
    for (const status of statuses) {
      const meta = getOrderStatusMeta(status);
      expect(meta.code).toBe(status);
      expect(meta.label.length).toBeGreaterThan(0);
    }

    expect(getOrderStatusMeta("FUTURE_STATUS")).toEqual({
      code: "FUTURE_STATUS",
      label: "FUTURE_STATUS",
      description: "Current status unavailable.",
      tone: "neutral",
    });
  });

  it("identifies cancellable statuses and timeline progression", () => {
    expect(isCancellableOrderStatus("PENDING_PAYMENT")).toBe(true);
    expect(isCancellableOrderStatus("PAID")).toBe(true);
    expect(isCancellableOrderStatus("ACCEPTED")).toBe(false);
    expect(isCancellableOrderStatus("DELIVERED")).toBe(false);
    expect(getOrderTimelineIndex("PENDING_ACCEPTANCE")).toBe(
      getOrderTimelineIndex("PAID"),
    );
  });
});
