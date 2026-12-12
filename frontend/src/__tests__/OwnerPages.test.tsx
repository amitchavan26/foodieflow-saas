import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import OwnerDashboardPage from "@/app/owner/page";
import OwnerOrdersPage from "@/app/owner/orders/page";
import { ToastProvider } from "@/components/ui/toast";
import * as api from "@/lib/api";
import { setToken } from "@/lib/auth";
import { MAX_MENU_ITEM_PRICE_PAISE, parseRupeesToPaise } from "@/lib/format";

const pushMock = vi.fn();
const routerMock = { push: pushMock, replace: pushMock, back: vi.fn() };
vi.mock("next/navigation", () => ({
  useRouter: () => routerMock,
}));

const SAMPLE_RESTAURANT: api.OwnerRestaurant = {
  id: "rest-1",
  ownerUserId: "owner-1",
  name: "Pizza Paradise",
  slug: "pizza-paradise",
  description: "Wood fired",
  cuisine: "Italian",
  phone: "9876543210",
  addressLine: "123 FC Road, Pune",
  latitude: 18.5204,
  longitude: 73.8567,
  status: "ACTIVE",
  paused: false,
  prepTimeMinutes: 25,
  deliveryRadiusMeters: 5000,
  openingHours: [{ dayOfWeek: 1, openTime: "09:00", closeTime: "22:00", closed: false }],
};

describe("Owner Dashboard & Live Order Board", () => {
  beforeEach(() => {
    localStorage.clear();
    setToken("owner-jwt");
    pushMock.mockReset();
    vi.restoreAllMocks();
    Object.defineProperty(document, "visibilityState", {
      configurable: true,
      value: "visible",
    });
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it("converts rupees with up to 2 decimals to paise and enforces backend price cap", () => {
    expect(parseRupeesToPaise("249.50")).toEqual({ paise: 24950 });
    expect(parseRupeesToPaise("19.99")).toEqual({ paise: 1999 });
    expect(parseRupeesToPaise("5000")).toEqual({ paise: MAX_MENU_ITEM_PRICE_PAISE });
    expect(parseRupeesToPaise("5000.01").error).toMatch(/cannot exceed/i);
    expect(parseRupeesToPaise("12.345").error).toMatch(/2 decimal/i);
    expect(parseRupeesToPaise("0").error).toMatch(/greater than/i);
  });

  it("renders only valid order transitions and requires a 300-char max reject reason", async () => {
    const user = userEvent.setup();
    vi.spyOn(api, "fetchOwnerRestaurant").mockResolvedValue(SAMPLE_RESTAURANT);
    vi.spyOn(api, "fetchOwnerOrders").mockResolvedValue({
      content: [
        {
          id: "ord-paid-1",
          restaurantId: "rest-1",
          status: "PAID",
          customerFirstName: "Asha",
          deliveryAddress: "Kothrud, Pune",
          totalAmountInCents: 49900,
          rejectionReason: null,
          createdAt: "2026-12-12T05:00:00Z",
          paidAt: "2026-12-12T05:01:00Z",
          acceptedAt: null,
          preparingAt: null,
          readyAt: null,
          cancelledAt: null,
          items: [{ name: "Margherita", quantity: 1, priceInCents: 49900 }],
        },
        {
          id: "ord-ready-1",
          restaurantId: "rest-1",
          status: "READY",
          customerFirstName: "Rohan",
          deliveryAddress: "Baner, Pune",
          totalAmountInCents: 29900,
          rejectionReason: null,
          createdAt: "2026-12-12T05:00:00Z",
          paidAt: "2026-12-12T05:01:00Z",
          acceptedAt: "2026-12-12T05:02:00Z",
          preparingAt: "2026-12-12T05:03:00Z",
          readyAt: "2026-12-12T05:10:00Z",
          cancelledAt: null,
          items: [{ name: "Pasta", quantity: 1, priceInCents: 29900 }],
          driverAssigned: true,
          driverFirstName: "Vikram",
          deliveryStatus: "ASSIGNED",
        },
      ],
      page: 0,
      size: 50,
      totalElements: 2,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });
    const rejectSpy = vi.spyOn(api, "rejectOwnerOrder").mockResolvedValue({
      id: "ord-paid-1",
      restaurantId: "rest-1",
      status: "CANCELLED",
      customerFirstName: "Asha",
      deliveryAddress: "Kothrud, Pune",
      totalAmountInCents: 49900,
      rejectionReason: "Sold out",
      createdAt: "2026-12-12T05:00:00Z",
      paidAt: "2026-12-12T05:01:00Z",
      acceptedAt: null,
      preparingAt: null,
      readyAt: null,
      cancelledAt: "2026-12-12T05:05:00Z",
      items: [{ name: "Margherita", quantity: 1, priceInCents: 49900 }],
    });

    render(
      <ToastProvider>
        <OwnerOrdersPage />
      </ToastProvider>,
    );

    expect(await screen.findByText(/Customer: Asha/)).toBeInTheDocument();
    expect(screen.getByText(/Driver assigned: Vikram \(ASSIGNED\)/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Accept Order" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Mark Ready" })).not.toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Reject Order" }));
    expect(screen.getByText("0/300 characters")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Confirm Reject" }));
    expect(await screen.findByText(/Please provide a rejection reason/i)).toBeInTheDocument();
    expect(rejectSpy).not.toHaveBeenCalled();

    await user.type(screen.getByLabelText("Rejection reason"), "Sold out");
    expect(screen.getByText("8/300 characters")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Confirm Reject" }));
    await waitFor(() =>
      expect(rejectSpy).toHaveBeenCalledWith("rest-1", "ord-paid-1", "Sold out"),
    );
  });

  it("highlights newly arrived PAID orders without sound and pauses 10s polling when hidden", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    vi.spyOn(api, "fetchOwnerRestaurant").mockResolvedValue(SAMPLE_RESTAURANT);
    const ordersSpy = vi
      .spyOn(api, "fetchOwnerOrders")
      .mockResolvedValueOnce({
        content: [],
        page: 0,
        size: 50,
        totalElements: 0,
        totalPages: 0,
        first: true,
        last: true,
        empty: true,
      })
      .mockResolvedValueOnce({
        content: [
          {
            id: "ord-new-1",
            restaurantId: "rest-1",
            status: "PAID",
            customerFirstName: "Meera",
            deliveryAddress: "Viman Nagar",
            totalAmountInCents: 35000,
            rejectionReason: null,
            createdAt: "2026-12-12T06:00:00Z",
            paidAt: "2026-12-12T06:01:00Z",
            acceptedAt: null,
            preparingAt: null,
            readyAt: null,
            cancelledAt: null,
            items: [{ name: "Biryani", quantity: 1, priceInCents: 35000 }],
          },
        ],
        page: 0,
        size: 50,
        totalElements: 1,
        totalPages: 1,
        first: true,
        last: true,
        empty: false,
      });

    render(
      <ToastProvider>
        <OwnerOrdersPage />
      </ToastProvider>,
    );

    expect(await screen.findByText("No orders in this view")).toBeInTheDocument();
    expect(ordersSpy).toHaveBeenCalledTimes(1);

    Object.defineProperty(document, "visibilityState", {
      configurable: true,
      value: "hidden",
    });
    await vi.advanceTimersByTimeAsync(20_000);
    expect(ordersSpy).toHaveBeenCalledTimes(1);

    Object.defineProperty(document, "visibilityState", {
      configurable: true,
      value: "visible",
    });
    document.dispatchEvent(new Event("visibilitychange"));
    expect(await screen.findByText("New")).toBeInTheDocument();
    expect(screen.getByText(/Customer: Meera/)).toBeInTheDocument();
  });

  it("handles 401 on owner pages by redirecting to /login without token", async () => {
    localStorage.clear();
    render(
      <ToastProvider>
        <OwnerOrdersPage />
      </ToastProvider>,
    );
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/login"));
  });

  it("validates opening hours (close after open) and maps server field errors", async () => {
    const user = userEvent.setup();
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "owner-1",
      email: "owner@test.com",
      fullName: "Test Owner",
      role: "RESTAURANT_OWNER",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchOwnerRestaurant").mockResolvedValue(SAMPLE_RESTAURANT);
    vi.spyOn(api, "fetchOwnerCategories").mockResolvedValue([]);
    vi.spyOn(api, "fetchOwnerMenuItems").mockResolvedValue([]);
    const updateSpy = vi
      .spyOn(api, "updateOwnerRestaurant")
      .mockRejectedValue(
        new api.ApiError("Invalid phone", 400, { phone: "Phone format is invalid" }),
      );

    render(
      <ToastProvider>
        <OwnerDashboardPage />
      </ToastProvider>,
    );

    expect(await screen.findByRole("heading", { name: "Pizza Paradise" })).toBeInTheDocument();

    const monClose = screen.getByLabelText("Close (Monday)");
    fireEvent.change(monClose, { target: { value: "08:00" } });
    await user.click(screen.getByRole("button", { name: "Save Profile" }));

    expect(
      await screen.findByText("Close time must be after open time for Monday."),
    ).toBeInTheDocument();
    expect(updateSpy).not.toHaveBeenCalled();

    fireEvent.change(monClose, { target: { value: "22:00" } });
    await user.click(screen.getByRole("button", { name: "Save Profile" }));
    expect(await screen.findByText("Phone format is invalid")).toBeInTheDocument();
  });

  it("validates menu item form errors, maps server errors, confirms category delete, and rolls back optimistic availability toggle", async () => {
    const user = userEvent.setup();
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "owner-1",
      email: "owner@test.com",
      fullName: "Test Owner",
      role: "RESTAURANT_OWNER",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchOwnerRestaurant").mockResolvedValue(SAMPLE_RESTAURANT);
    vi.spyOn(api, "fetchOwnerCategories").mockResolvedValue([
      { id: "cat-1", name: "Pizzas", sortOrder: 1 },
    ]);
    vi.spyOn(api, "fetchOwnerMenuItems").mockResolvedValue([
      {
        id: "item-1",
        categoryId: "cat-1",
        name: "Margherita",
        description: "Classic",
        priceInCents: 29900,
        isAvailable: true,
      },
    ]);
    const deleteCatSpy = vi.spyOn(api, "deleteOwnerCategory").mockResolvedValue(undefined);
    const createItemSpy = vi
      .spyOn(api, "createOwnerMenuItem")
      .mockRejectedValue(
        new api.ApiError("Server rejected", 400, { name: "Duplicate menu item name" }),
      );
    vi.spyOn(api, "updateOwnerMenuItem").mockRejectedValue(new Error("Network error"));

    render(
      <ToastProvider>
        <OwnerDashboardPage />
      </ToastProvider>,
    );

    expect(await screen.findByText("Margherita")).toBeInTheDocument();

    // Menu item client price cap validation
    await user.type(screen.getByLabelText("Item Name"), "Gold Pizza");
    await user.type(screen.getByLabelText("Price (₹)"), "9999");
    await user.click(screen.getByRole("button", { name: "Add Item" }));
    expect(await screen.findByText(/Price cannot exceed/i)).toBeInTheDocument();
    expect(createItemSpy).not.toHaveBeenCalled();

    // Server field mapping on valid price
    await user.clear(screen.getByLabelText("Price (₹)"));
    await user.type(screen.getByLabelText("Price (₹)"), "250.50");
    await user.click(screen.getByRole("button", { name: "Add Item" }));
    expect(await screen.findByText("Duplicate menu item name")).toBeInTheDocument();
    expect(createItemSpy).toHaveBeenCalledWith(
      "rest-1",
      expect.objectContaining({ name: "Gold Pizza", priceInCents: 25050 }),
    );

    // Optimistic availability toggle + rollback on failure
    await user.click(screen.getByRole("button", { name: "Mark Unavailable" }));
    expect((await screen.findAllByText("Network error")).length).toBeGreaterThanOrEqual(1);
    expect(screen.getByRole("button", { name: "Mark Unavailable" })).toBeInTheDocument();

    // Delete category dialog states items become uncategorised
    await user.click(screen.getByRole("button", { name: "Delete category Pizzas" }));
    expect(
      await screen.findByText("Items in this category will become uncategorised."),
    ).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Confirm Delete" }));
    await waitFor(() => expect(deleteCatSpy).toHaveBeenCalledWith("rest-1", "cat-1"));
    expect(await screen.findByText("Uncategorised")).toBeInTheDocument();
  });

  it("handles owner order transitions, manual refresh, and API 401 redirect", async () => {
    const user = userEvent.setup();
    vi.spyOn(api, "fetchOwnerRestaurant").mockResolvedValue(SAMPLE_RESTAURANT);
    vi.spyOn(api, "fetchOwnerOrders").mockResolvedValue({
      content: [
        {
          id: "ord-acc-1",
          restaurantId: "rest-1",
          status: "PAID",
          customerFirstName: "Neha",
          deliveryAddress: "Aundh, Pune",
          totalAmountInCents: 32000,
          rejectionReason: null,
          createdAt: "2026-12-12T05:00:00Z",
          paidAt: "2026-12-12T05:01:00Z",
          acceptedAt: null,
          preparingAt: null,
          readyAt: null,
          cancelledAt: null,
          items: [{ name: "Pasta", quantity: 1, priceInCents: 32000 }],
        },
      ],
      page: 0,
      size: 50,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });
    const acceptSpy = vi.spyOn(api, "acceptOwnerOrder").mockResolvedValue({
      id: "ord-acc-1",
      restaurantId: "rest-1",
      status: "ACCEPTED",
      customerFirstName: "Neha",
      deliveryAddress: "Aundh, Pune",
      totalAmountInCents: 32000,
      rejectionReason: null,
      createdAt: "2026-12-12T05:00:00Z",
      paidAt: "2026-12-12T05:01:00Z",
      acceptedAt: "2026-12-12T05:02:00Z",
      preparingAt: null,
      readyAt: null,
      cancelledAt: null,
      items: [{ name: "Pasta", quantity: 1, priceInCents: 32000 }],
    });

    const view = render(
      <ToastProvider>
        <OwnerOrdersPage />
      </ToastProvider>,
    );

    await user.click(await screen.findByRole("button", { name: "Accept Order" }));
    await waitFor(() => expect(acceptSpy).toHaveBeenCalledWith("rest-1", "ord-acc-1"));
    expect(await screen.findByRole("button", { name: "Start Preparing" })).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Refresh" }));
    await waitFor(() => expect(api.fetchOwnerOrders).toHaveBeenCalledTimes(2));
    view.unmount();

    vi.spyOn(api, "fetchOwnerRestaurant").mockRejectedValue(new api.ApiError("Unauthorized", 401));
    render(
      <ToastProvider>
        <OwnerOrdersPage />
      </ToastProvider>,
    );
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/login"));
  });

  it("supports restaurant pause/resume, geolocation helper, menu item soft delete, and 401 on /owner", async () => {
    const user = userEvent.setup();
    Object.defineProperty(navigator, "geolocation", {
      configurable: true,
      value: {
        getCurrentPosition: vi.fn((ok: PositionCallback) =>
          ok({ coords: { latitude: 18.5314, longitude: 73.8446 } } as GeolocationPosition),
        ),
      },
    });
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "owner-1",
      email: "owner@test.com",
      fullName: "Test Owner",
      role: "RESTAURANT_OWNER",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchOwnerRestaurant").mockResolvedValue(SAMPLE_RESTAURANT);
    vi.spyOn(api, "fetchOwnerCategories").mockResolvedValue([]);
    vi.spyOn(api, "fetchOwnerMenuItems").mockResolvedValue([
      {
        id: "item-del-1",
        categoryId: null,
        name: "Garlic Bread",
        description: "Crispy",
        priceInCents: 14900,
        isAvailable: true,
      },
    ]);
    const pauseSpy = vi.spyOn(api, "pauseOwnerRestaurant").mockResolvedValue({
      ...SAMPLE_RESTAURANT,
      paused: true,
    });
    const deleteItemSpy = vi.spyOn(api, "deleteOwnerMenuItem").mockResolvedValue(undefined);

    const view = render(
      <ToastProvider>
        <OwnerDashboardPage />
      </ToastProvider>,
    );

    expect(await screen.findByText("Garlic Bread")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Pause Storefront" }));
    await waitFor(() => expect(pauseSpy).toHaveBeenCalledWith("rest-1"));
    expect(await screen.findByText("Paused")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Use my location" }));
    expect(screen.getByLabelText("Latitude")).toHaveValue(18.5314);
    expect(screen.getByLabelText("Longitude")).toHaveValue(73.8446);

    await user.click(screen.getByRole("button", { name: "Delete item Garlic Bread" }));
    await user.click(await screen.findByRole("button", { name: "Confirm Delete" }));
    await waitFor(() => expect(deleteItemSpy).toHaveBeenCalledWith("rest-1", "item-del-1"));
    view.unmount();

    vi.spyOn(api, "fetchMe").mockRejectedValue(new api.ApiError("Session expired", 401));
    render(
      <ToastProvider>
        <OwnerDashboardPage />
      </ToastProvider>,
    );
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/login"));
  });
});
