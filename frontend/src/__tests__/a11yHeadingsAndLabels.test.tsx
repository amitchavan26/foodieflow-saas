import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { CartProvider, resetCartCacheForTest } from "@/context/CartContext";
import { ToastProvider } from "@/components/ui/toast";
import * as api from "@/lib/api";
import { setToken } from "@/lib/auth";
import Home from "@/app/page";
import LoginPage from "@/app/login/page";
import RegisterPage from "@/app/register/page";
import RestaurantClient from "@/app/restaurants/[id]/RestaurantClient";
import TrackOrderPage from "@/app/orders/[id]/track/page";
import MyOrdersPage from "@/app/profile/orders/page";
import NotificationsPage from "@/app/notifications/page";
import OwnerDashboardPage from "@/app/owner/page";
import OwnerOrdersPage from "@/app/owner/orders/page";
import DriverDashboardPage from "@/app/driver/page";
import PartnerRestaurantPage from "@/app/partner/restaurant/page";
import PartnerDriverPage from "@/app/partner/driver/page";
import AdminConsolePage from "@/app/admin/page";

const pushMock = vi.fn();
const routerMock = { push: pushMock, replace: pushMock, back: vi.fn() };
const emptySearchParams = new URLSearchParams();
const defaultParams = { id: "ord-1" };
vi.mock("next/navigation", () => ({
  useRouter: () => routerMock,
  useSearchParams: () => emptySearchParams,
  useParams: () => defaultParams,
}));

function assertHeadingOrder(container: HTMLElement) {
  const headings = Array.from(container.querySelectorAll("h1, h2, h3, h4, h5, h6"));
  expect(headings.length).toBeGreaterThanOrEqual(1);
  const levels = headings.map((h) => Number(h.tagName.slice(1)));
  expect(levels[0]).toBe(1);
  expect(levels.filter((l) => l === 1).length).toBe(1);
  for (let i = 1; i < levels.length; i += 1) {
    expect(levels[i] - levels[i - 1]).toBeLessThanOrEqual(1);
  }
}

function assertEveryControlAccessible(container: HTMLElement) {
  const controls = Array.from(container.querySelectorAll("input, select, textarea"));
  for (const el of controls) {
    const id = el.getAttribute("id");
    const label = id ? container.querySelector(`label[for="${id}"]`)?.textContent?.trim() : null;
    const ariaLabel = el.getAttribute("aria-label")?.trim();
    const accessibleName = label || ariaLabel;
    expect(accessibleName, `Unlabeled control: ${el.outerHTML}`).toBeTruthy();
    if (label) {
      expect(screen.getAllByLabelText(label).length).toBeGreaterThanOrEqual(1);
    } else if (ariaLabel) {
      expect(screen.getAllByLabelText(ariaLabel).length).toBeGreaterThanOrEqual(1);
    }
  }
}

describe("Heading order and form-label accessibility across pages", () => {
  beforeEach(() => {
    localStorage.clear();
    resetCartCacheForTest();
    pushMock.mockReset();
    vi.restoreAllMocks();
    global.fetch = vi.fn().mockRejectedValue(new Error("no-sse-in-unit")) as typeof fetch;
  });

  it("Home page has valid heading order and labeled controls (including manual coordinates)", async () => {
    const user = userEvent.setup();
    vi.spyOn(api, "fetchRestaurants").mockResolvedValue([
      {
        id: "r1",
        name: "Pizza Paradise",
        addressLine: "123 FC Road",
        cuisine: "Italian",
        prepTimeMinutes: 25,
        distanceMeters: 200,
      },
    ]);

    const { container } = render(<Home />);
    await screen.findByText("Pizza Paradise");
    await user.click(screen.getByRole("button", { name: "Coordinates" }));

    assertHeadingOrder(container);
    assertEveryControlAccessible(container);
    expect(screen.getByRole("searchbox", { name: "Search restaurants" })).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Radius" })).toBeInTheDocument();
  });

  it("Login and Register pages have valid heading order and labeled controls", () => {
    const loginView = render(<LoginPage />);
    assertHeadingOrder(loginView.container);
    assertEveryControlAccessible(loginView.container);
    expect(screen.getByLabelText("Email address")).toBeInTheDocument();
    expect(screen.getByLabelText("Password")).toBeInTheDocument();
    loginView.unmount();

    const regView = render(<RegisterPage />);
    assertHeadingOrder(regView.container);
    assertEveryControlAccessible(regView.container);
    expect(screen.getByLabelText("Full name")).toBeInTheDocument();
    expect(screen.getByLabelText("Email address")).toBeInTheDocument();
    expect(screen.getByLabelText("Password")).toBeInTheDocument();
  });

  it("RestaurantClient has valid heading order and labeled delivery address", async () => {
    vi.spyOn(api, "fetchRestaurantDetail").mockResolvedValue({
      id: "r1",
      name: "Pizza Paradise",
      slug: "pizza-paradise",
      description: "Wood-fired",
      cuisine: "Italian",
      phone: "9999999999",
      addressLine: "123 FC Road",
      latitude: 18.5204,
      longitude: 73.8567,
      status: "ACTIVE",
      prepTimeMinutes: 25,
      deliveryRadiusMeters: 5000,
      openingHours: [],
      categories: [{ id: "c1", name: "Pizzas", sortOrder: 1 }],
      menuItems: [
        {
          id: "m1",
          categoryId: "c1",
          name: "Margherita",
          description: "Classic",
          priceInCents: 29900,
          isAvailable: true,
        },
      ],
    });

    const { container } = render(
      <ToastProvider>
        <CartProvider>
          <RestaurantClient restaurantId="r1" />
        </CartProvider>
      </ToastProvider>,
    );
    await screen.findByRole("heading", { name: "Pizza Paradise" });
    assertHeadingOrder(container);
    assertEveryControlAccessible(container);
    expect(screen.getByLabelText("Delivery address")).toBeInTheDocument();
  });

  it("TrackOrderPage, MyOrdersPage, and NotificationsPage have valid heading order", async () => {
    setToken("cust-jwt");
    vi.spyOn(api, "fetchOrder").mockResolvedValue({
      id: "ord-1",
      status: "PAID",
      totalInCents: 25000,
      deliveryAddress: "FC Road",
      createdAt: "2026-12-12T05:00:00Z",
      items: [],
    });
    const trackView = render(<TrackOrderPage />);
    await screen.findByRole("heading", { name: "Order Tracking" });
    assertHeadingOrder(trackView.container);
    trackView.unmount();

    vi.spyOn(api, "fetchMyOrders").mockResolvedValue({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });
    const ordersView = render(<MyOrdersPage />);
    await waitFor(() => expect(screen.getByRole("heading", { name: "My Orders" })).toBeInTheDocument());
    assertHeadingOrder(ordersView.container);
    ordersView.unmount();

    vi.spyOn(api, "fetchNotifications").mockResolvedValue({
      content: [
        {
          id: "n1",
          type: "ORDER_PAID",
          title: "Order confirmed",
          body: "Confirmed",
          createdAt: "2026-12-12T05:00:00Z",
          read: false,
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });
    const notifView = render(<NotificationsPage />);
    await screen.findByText("Order confirmed");
    assertHeadingOrder(notifView.container);
  });

  it("OwnerDashboardPage and OwnerOrdersPage have valid heading order and labeled controls", async () => {
    setToken("owner-jwt");
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "owner-1",
      email: "owner@test.com",
      fullName: "Test Owner",
      role: "RESTAURANT_OWNER",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchOwnerRestaurant").mockResolvedValue({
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
    });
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
    vi.spyOn(api, "fetchOwnerOrders").mockResolvedValue({
      content: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });

    const dashView = render(
      <ToastProvider>
        <OwnerDashboardPage />
      </ToastProvider>,
    );
    await screen.findByRole("heading", { name: "Pizza Paradise" });
    assertHeadingOrder(dashView.container);
    assertEveryControlAccessible(dashView.container);
    dashView.unmount();

    const ordersView = render(
      <ToastProvider>
        <OwnerOrdersPage />
      </ToastProvider>,
    );
    await screen.findByRole("heading", { name: /Live Order Board/ });
    assertHeadingOrder(ordersView.container);
    assertEveryControlAccessible(ordersView.container);
  });

  it("DriverDashboardPage has valid heading order and labeled controls", async () => {
    setToken("drv-jwt");
    vi.spyOn(api, "fetchDriverProfile").mockResolvedValue({
      id: "drv-1",
      userId: "u-drv",
      vehicleType: "BIKE",
      licenseNumber: "MH12-100",
      status: "OFFLINE",
      hasLocation: true,
      latitude: 18.52,
      longitude: 73.85,
      lastLocationAt: "2026-12-12T05:00:00Z",
      availableSince: null,
    });
    vi.spyOn(api, "fetchDriverOrders").mockResolvedValue({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });

    const { container } = render(
      <ToastProvider>
        <DriverDashboardPage />
      </ToastProvider>,
    );
    await screen.findByRole("heading", { name: "Driver Hub" });
    assertHeadingOrder(container);
    assertEveryControlAccessible(container);
    expect(screen.getByLabelText("Latitude")).toBeInTheDocument();
    expect(screen.getByLabelText("Longitude")).toBeInTheDocument();
  });

  it("PartnerRestaurantPage and PartnerDriverPage have valid heading order and labeled controls", async () => {
    setToken("cust-jwt");
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "u1",
      email: "cust@test.com",
      fullName: "Asha",
      role: "CUSTOMER",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchOnboardingStatus").mockResolvedValue(null);
    vi.spyOn(api, "fetchDriverOnboardingStatus").mockResolvedValue(null);

    const restPartnerView = render(
      <ToastProvider>
        <PartnerRestaurantPage />
      </ToastProvider>,
    );
    await screen.findByRole("heading", { name: "Partner Your Restaurant" });
    assertHeadingOrder(restPartnerView.container);
    assertEveryControlAccessible(restPartnerView.container);
    expect(screen.getByLabelText("Restaurant Name")).toBeInTheDocument();
    restPartnerView.unmount();

    const drvPartnerView = render(
      <ToastProvider>
        <PartnerDriverPage />
      </ToastProvider>,
    );
    await screen.findByRole("heading", { name: "Deliver with FoodieFlow" });
    assertHeadingOrder(drvPartnerView.container);
    assertEveryControlAccessible(drvPartnerView.container);
    expect(screen.getByLabelText("Driver License Number")).toBeInTheDocument();
  });

  it("AdminConsolePage has valid heading order and labeled controls", async () => {
    setToken("admin-jwt");
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "adm-1",
      email: "admin@test.com",
      fullName: "Dev Admin",
      role: "ADMIN",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchAdminRestaurants").mockResolvedValue({
      content: [],
      page: 0,
      size: 15,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });

    const { container } = render(
      <ToastProvider>
        <AdminConsolePage />
      </ToastProvider>,
    );
    await screen.findByRole("heading", { name: "Admin Console" });
    assertHeadingOrder(container);
    assertEveryControlAccessible(container);
    expect(screen.getByLabelText("Search Restaurants")).toBeInTheDocument();
  });
});
