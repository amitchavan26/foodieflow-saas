import { afterEach, describe, expect, it, vi } from "vitest";
import { renderToString } from "react-dom/server";
import { render } from "@testing-library/react";
import { CartProvider, resetCartCacheForTest, useCart } from "@/context/CartContext";
import Navbar from "@/components/Navbar";

vi.mock("next/navigation", () => ({
  usePathname: () => "/",
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), back: vi.fn() }),
}));

function CartProbe() {
  const { items, totalQuantity } = useCart();
  return <div data-testid="probe">{`${items.length}:${totalQuantity}`}</div>;
}

describe("Hydration safety", () => {
  afterEach(() => {
    localStorage.clear();
    resetCartCacheForTest();
    vi.restoreAllMocks();
  });

  it("CartProvider renders empty server snapshot in SSR and hydrates client localStorage without errors", () => {
    localStorage.setItem(
      "foodieflow-cart",
      JSON.stringify({
        restaurantId: "r1",
        restaurantName: "Test",
        items: [{ id: "i1", name: "Item", priceInCents: 1000, quantity: 3 }],
      }),
    );
    resetCartCacheForTest();

    const ssrMarkup = renderToString(
      <CartProvider>
        <CartProbe />
      </CartProvider>,
    );
    expect(ssrMarkup).toContain("0:0");

    const errorSpy = vi.spyOn(console, "error");
    const { getByTestId } = render(
      <CartProvider>
        <CartProbe />
      </CartProvider>,
    );
    expect(getByTestId("probe")).toHaveTextContent("1:3");
    expect(errorSpy).not.toHaveBeenCalled();
  });

  it("Navbar SSR renders logged-out links without hydration errors even with token in localStorage", () => {
    localStorage.setItem("foodieflow_jwt", "tok");
    const ssrMarkup = renderToString(
      <CartProvider>
        <Navbar />
      </CartProvider>,
    );
    expect(ssrMarkup).toContain("Sign in");
    expect(ssrMarkup).not.toContain("unread-badge");
  });
});
