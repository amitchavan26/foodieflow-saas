import { afterEach, describe, expect, it, vi } from "vitest";
import { renderToString } from "react-dom/server";
import { hydrateRoot } from "react-dom/client";
import { act, render } from "@testing-library/react";
import { CartProvider, resetCartCacheForTest, useCart } from "@/context/CartContext";
import Navbar from "@/components/Navbar";

vi.mock("next/navigation", () => ({
  usePathname: () => "/notifications",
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

  it("Navbar SSR HTML hydrates cleanly with populated cart and JWT in localStorage", async () => {
    localStorage.setItem("foodieflow_jwt", "tok");
    localStorage.setItem(
      "foodieflow-cart",
      JSON.stringify({
        restaurantId: "rest-1",
        restaurantName: "Pizza Paradise",
        items: [{ id: "i1", name: "Margherita", priceInCents: 49900, quantity: 1 }],
      }),
    );
    resetCartCacheForTest();

    // SSR output never includes localStorage-backed cart badge or unread bell
    const ssrHtml = renderToString(
      <CartProvider>
        <Navbar />
      </CartProvider>,
    );
    expect(ssrHtml).toContain("Sign in");
    expect(ssrHtml).not.toContain("Open cart with");

    const container = document.createElement("div");
    container.innerHTML = ssrHtml;
    document.body.appendChild(container);

    const recoverableErrors: unknown[] = [];
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});

    const root = await act(async () =>
      hydrateRoot(
        container,
        <CartProvider>
          <Navbar />
        </CartProvider>,
        {
          onRecoverableError: (err) => {
            recoverableErrors.push(err);
          },
        },
      ),
    );

    expect(recoverableErrors).toEqual([]);
    expect(errorSpy).not.toHaveBeenCalled();

    await act(async () => {
      root.unmount();
    });
    container.remove();
  });
});
