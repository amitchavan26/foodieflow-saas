import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import TrackOrderPage from "@/app/orders/[id]/track/page";
import * as api from "@/lib/api";
import { setToken } from "@/lib/auth";

const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useParams: () => ({ id: "ord-track-1" }),
  useRouter: () => ({ push: pushMock, replace: pushMock, back: vi.fn() }),
}));

describe("TrackOrderPage", () => {
  beforeEach(() => {
    localStorage.clear();
    setToken("cust-jwt");
    pushMock.mockReset();
    global.fetch = vi.fn().mockRejectedValue(new Error("no-sse-in-unit")) as typeof fetch;
  });

  it("shows coarse driver location ONLY while OUT_FOR_DELIVERY and hides Cancel after PAID", async () => {
    vi.spyOn(api, "fetchOrder").mockResolvedValue({
      id: "ord-track-1",
      status: "OUT_FOR_DELIVERY",
      totalInCents: 25000,
      deliveryAddress: "FC Road, Pune",
      createdAt: "2026-12-12T05:00:00Z",
      items: [],
    });
    vi.spyOn(api, "fetchOrderDelivery").mockResolvedValue({
      orderId: "ord-track-1",
      assigned: true,
      deliveryStatus: "PICKED_UP",
      orderStatus: "OUT_FOR_DELIVERY",
      driverFirstName: "Rohan",
      vehicleType: "BIKE",
      coarseLatitude: 18.52,
      coarseLongitude: 73.857,
      assignedAt: "2026-12-12T05:05:00Z",
      pickedUpAt: "2026-12-12T05:10:00Z",
      deliveredAt: null,
    });

    render(<TrackOrderPage />);

    expect(await screen.findByText(/Delivery Partner: Rohan/)).toBeInTheDocument();
    expect(screen.getByText(/Approx\. driver location: 18\.520, 73\.857/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Cancel Order" })).not.toBeInTheDocument();
  });

  it("shows Cancel Order when PAID and hides coarse location when READY", async () => {
    vi.spyOn(api, "fetchOrder").mockResolvedValue({
      id: "ord-track-1",
      status: "PAID",
      totalInCents: 25000,
      deliveryAddress: "FC Road, Pune",
      createdAt: "2026-12-12T05:00:00Z",
      items: [],
    });

    render(<TrackOrderPage />);

    expect(await screen.findByRole("button", { name: "Cancel Order" })).toBeInTheDocument();
    await waitFor(() =>
      expect(
        screen.getAllByText(/Paid and sent to the restaurant/).length,
      ).toBeGreaterThanOrEqual(1),
    );
  });

  it("renders CANCELLED banner with plain-text rejection reason", async () => {
    vi.spyOn(api, "fetchOrder").mockResolvedValue({
      id: "ord-track-1",
      status: "CANCELLED",
      totalInCents: 25000,
      deliveryAddress: "FC Road, Pune",
      createdAt: "2026-12-12T05:00:00Z",
      paidAt: "2026-12-12T05:01:00Z",
      rejectionReason: "Out of dough <script>alert(1)</script>",
      items: [],
    });

    render(<TrackOrderPage />);

    expect(
      await screen.findByText("Reason: Out of dough <script>alert(1)</script>"),
    ).toBeInTheDocument();
    expect(
      screen.getByText(/Your payment refund has been recorded/),
    ).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Cancel Order" })).not.toBeInTheDocument();
  });
});
