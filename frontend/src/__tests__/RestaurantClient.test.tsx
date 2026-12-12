import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import RestaurantClient from "@/app/restaurants/[id]/RestaurantClient";
import { CartProvider, resetCartCacheForTest } from "@/context/CartContext";
import { ToastProvider } from "@/components/ui/toast";
import * as api from "@/lib/api";
import { setToken } from "@/lib/auth";

const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: pushMock, replace: pushMock, back: vi.fn() }),
}));

describe("RestaurantClient menu and cart switch dialog", () => {
  beforeEach(() => {
    localStorage.clear();
    resetCartCacheForTest();
    pushMock.mockReset();
    vi.restoreAllMocks();
  });

  it("renders informational opening hours, grouped categories, and in-page switch dialog", async () => {
    const user = userEvent.setup();
    localStorage.setItem(
      "foodieflow-cart",
      JSON.stringify({
        restaurantId: "other-rest",
        restaurantName: "Other Bistro",
        items: [{ id: "old-item", name: "Soup", priceInCents: 12000, quantity: 1 }],
      }),
    );

    vi.spyOn(api, "fetchRestaurantDetail").mockResolvedValue({
      id: "rest-new",
      name: "Pizza Paradise",
      slug: "pizza-paradise",
      description: "Wood-fired pies",
      cuisine: "Italian",
      phone: "9999999999",
      addressLine: "123 FC Road, Pune",
      latitude: 18.5204,
      longitude: 73.8567,
      status: "ACTIVE",
      prepTimeMinutes: 25,
      deliveryRadiusMeters: 5000,
      openingHours: [
        { dayOfWeek: 1, openTime: "09:00", closeTime: "22:00", closed: false },
      ],
      categories: [{ id: "cat-1", name: "Pizzas", sortOrder: 1 }],
      menuItems: [
        {
          id: "m1",
          categoryId: "cat-1",
          name: "Margherita",
          description: "Classic basil & mozzarella",
          priceInCents: 29900,
          isAvailable: true,
        },
        {
          id: "m2",
          categoryId: "cat-1",
          name: "Truffle Pie",
          description: null,
          priceInCents: 49900,
          isAvailable: false,
        },
      ],
    });

    render(
      <ToastProvider>
        <CartProvider>
          <RestaurantClient restaurantId="rest-new" />
        </CartProvider>
      </ToastProvider>,
    );

    expect(await screen.findByRole("heading", { name: "Pizza Paradise" })).toBeInTheDocument();
    expect(screen.getByText(/informational and do not restrict placing orders/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Unavailable" })).toBeDisabled();

    await user.click(screen.getByRole("button", { name: "Add" }));
    expect(
      screen.getByRole("dialog", { name: "Start a new cart?" }),
    ).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Replace cart" }));
    await waitFor(() =>
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument(),
    );
    expect(screen.getByTestId("qty-m1")).toHaveTextContent("1");
  });

  it("validates empty delivery address before calling createOrder", async () => {
    const user = userEvent.setup();
    setToken("cust-jwt");
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "u1",
      email: "cust@test.com",
      fullName: "Test Customer",
      role: "CUSTOMER",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchRestaurantDetail").mockResolvedValue({
      id: "rest-1",
      name: "Pizza Paradise",
      slug: "pizza-paradise",
      description: null,
      cuisine: "Italian",
      phone: "9999999999",
      addressLine: "123 FC Road, Pune",
      latitude: 18.5204,
      longitude: 73.8567,
      status: "ACTIVE",
      prepTimeMinutes: 25,
      deliveryRadiusMeters: 5000,
      openingHours: [],
      categories: [],
      menuItems: [
        {
          id: "m1",
          categoryId: null,
          name: "Margherita",
          description: null,
          priceInCents: 25000,
          isAvailable: true,
        },
      ],
    });
    const createSpy = vi.spyOn(api, "createOrder");

    render(
      <ToastProvider>
        <CartProvider>
          <RestaurantClient restaurantId="rest-1" />
        </CartProvider>
      </ToastProvider>,
    );

    await user.click(await screen.findByRole("button", { name: "Add" }));
    await user.click(screen.getByRole("button", { name: /Proceed to payment/i }));

    expect(await screen.findByText("Delivery address is required.")).toBeInTheDocument();
    expect(createSpy).not.toHaveBeenCalled();
  });
});
