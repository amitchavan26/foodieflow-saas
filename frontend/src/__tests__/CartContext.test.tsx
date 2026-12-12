import { beforeEach, describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import {
  CartProvider,
  MAX_CART_ITEM_QUANTITY,
  resetCartCacheForTest,
  useCart,
} from "@/context/CartContext";

function CartHarness({ targetRestaurant = "rest-1" }: { targetRestaurant?: string }) {
  const {
    restaurantId,
    items,
    totalInCents,
    totalQuantity,
    addItem,
    decrementItem,
    removeItem,
    clearCart,
  } = useCart();

  return (
    <div>
      <span data-testid="rest-id">{restaurantId ?? "none"}</span>
      <span data-testid="total-cents">{totalInCents}</span>
      <span data-testid="total-qty">{totalQuantity}</span>
      <ul data-testid="items">
        {items.map((item) => (
          <li key={item.id}>
            {item.name}:{item.quantity}
          </li>
        ))}
      </ul>
      <button
        type="button"
        onClick={() => {
          const res = addItem(
            { id: "item-1", name: "Margherita", priceInCents: 25000 },
            targetRestaurant,
            { restaurantName: "Pizza Paradise" },
          );
          document.body.dataset.lastAdd = res;
        }}
      >
        Add Margherita
      </button>
      <button
        type="button"
        onClick={() => {
          const res = addItem(
            { id: "item-2", name: "Pasta", priceInCents: 30000 },
            "rest-2",
            { restaurantName: "Deccan Pasta" },
          );
          document.body.dataset.lastAdd = res;
        }}
      >
        Add Other Conflict
      </button>
      <button
        type="button"
        onClick={() => {
          const res = addItem(
            { id: "item-2", name: "Pasta", priceInCents: 30000 },
            "rest-2",
            { restaurantName: "Deccan Pasta", replace: true },
          );
          document.body.dataset.lastAdd = res;
        }}
      >
        Replace With Other
      </button>
      <button type="button" onClick={() => decrementItem("item-1")}>
        Decrement Margherita
      </button>
      <button type="button" onClick={() => removeItem("item-1")}>
        Remove Margherita
      </button>
      <button type="button" onClick={() => clearCart()}>
        Clear
      </button>
    </div>
  );
}

describe("CartContext", () => {
  beforeEach(() => {
    localStorage.clear();
    resetCartCacheForTest();
    delete document.body.dataset.lastAdd;
  });

  it("adds, decrements, removes items and persists across remount", async () => {
    const user = userEvent.setup();
    const { unmount } = render(
      <CartProvider>
        <CartHarness />
      </CartProvider>,
    );

    await user.click(screen.getByRole("button", { name: "Add Margherita" }));
    await user.click(screen.getByRole("button", { name: "Add Margherita" }));
    expect(screen.getByTestId("rest-id")).toHaveTextContent("rest-1");
    expect(screen.getByTestId("total-qty")).toHaveTextContent("2");
    expect(screen.getByTestId("total-cents")).toHaveTextContent("50000");

    // Simulate page reload via fresh provider mount with same localStorage
    unmount();
    resetCartCacheForTest();
    render(
      <CartProvider>
        <CartHarness />
      </CartProvider>,
    );

    expect(screen.getByTestId("rest-id")).toHaveTextContent("rest-1");
    expect(screen.getByTestId("total-qty")).toHaveTextContent("2");

    await user.click(screen.getByRole("button", { name: "Decrement Margherita" }));
    expect(screen.getByTestId("total-qty")).toHaveTextContent("1");

    await user.click(screen.getByRole("button", { name: "Remove Margherita" }));
    expect(screen.getByTestId("rest-id")).toHaveTextContent("none");
    expect(screen.getByTestId("total-qty")).toHaveTextContent("0");
  });

  it("caps item quantity at backend maximum of 100", async () => {
    localStorage.setItem(
      "foodieflow-cart",
      JSON.stringify({
        restaurantId: "rest-1",
        restaurantName: "Pizza Paradise",
        items: [
          {
            id: "item-1",
            name: "Margherita",
            priceInCents: 25000,
            quantity: MAX_CART_ITEM_QUANTITY,
          },
        ],
      }),
    );

    const user = userEvent.setup();
    render(
      <CartProvider>
        <CartHarness />
      </CartProvider>,
    );

    await user.click(screen.getByRole("button", { name: "Add Margherita" }));
    expect(document.body.dataset.lastAdd).toBe("max_quantity");
    expect(screen.getByTestId("total-qty")).toHaveTextContent("100");
  });

  it("flags restaurant conflict without wiping until replace is confirmed", async () => {
    const user = userEvent.setup();
    render(
      <CartProvider>
        <CartHarness />
      </CartProvider>,
    );

    await user.click(screen.getByRole("button", { name: "Add Margherita" }));
    await user.click(screen.getByRole("button", { name: "Add Other Conflict" }));

    expect(document.body.dataset.lastAdd).toBe("conflict");
    expect(screen.getByTestId("rest-id")).toHaveTextContent("rest-1");
    expect(screen.getByTestId("items")).toHaveTextContent("Margherita:1");

    await user.click(screen.getByRole("button", { name: "Replace With Other" }));
    expect(document.body.dataset.lastAdd).toBe("added");
    expect(screen.getByTestId("rest-id")).toHaveTextContent("rest-2");
    expect(screen.getByTestId("items")).toHaveTextContent("Pasta:1");
  });
});
