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
    expect(container.querySelector('[aria-label="Notifications"]')).not.toBeNull();
    expect(container.querySelector('[aria-label="Open cart with 1 items"]')).not.toBeNull();

    await act(async () => {
      root.unmount();
    });
    container.remove();
  });

  it("proves unguarded localStorage read during hydrateRoot fails with React hydration mismatch", async () => {
    function UnguardedNavbarProbe({ forceServer }: { forceServer?: boolean }) {
      const hasJwt = forceServer ? false : Boolean(localStorage.getItem("foodieflow_jwt"));
      return <header>{hasJwt ? <button type="button">Notifications</button> : <a href="/login">Sign in</a>}</header>;
    }

    localStorage.setItem("foodieflow_jwt", "tok");
    const ssrHtml = renderToString(<UnguardedNavbarProbe forceServer />);
    expect(ssrHtml).toContain("Sign in");

    const container = document.createElement("div");
    container.innerHTML = ssrHtml;
    document.body.appendChild(container);

    const recoverableErrors: Error[] = [];
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});

    const root = await act(async () =>
      hydrateRoot(container, <UnguardedNavbarProbe />, {
        onRecoverableError: (err) => {
          recoverableErrors.push(err instanceof Error ? err : new Error(String(err)));
        },
      }),
    );

    expect(recoverableErrors.length).toBeGreaterThan(0);
    expect(recoverableErrors[0].message).toMatch(/Hydration failed|didn't match/i);

    await act(async () => {
      root.unmount();
    });
    container.remove();
    expect(errorSpy).toBeDefined();
  });
});
