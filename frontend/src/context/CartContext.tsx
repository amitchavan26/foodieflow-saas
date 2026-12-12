"use client";

import { createContext, useContext, useSyncExternalStore, ReactNode } from "react";

export const MAX_CART_ITEM_QUANTITY = 100;

export type CartItem = {
  id: string;
  name: string;
  priceInCents: number;
  quantity: number;
};

export type AddCartItemResult = "added" | "conflict" | "max_quantity";

type CartContextType = {
  restaurantId: string | null;
  restaurantName: string | null;
  items: CartItem[];
  addItem: (
    item: Omit<CartItem, "quantity">,
    restaurantId: string,
    options?: { restaurantName?: string; replace?: boolean },
  ) => AddCartItemResult;
  decrementItem: (id: string) => void;
  setItemQuantity: (id: string, quantity: number) => void;
  removeItem: (id: string) => void;
  clearCart: () => void;
  totalInCents: number;
  totalQuantity: number;
};

const CartContext = createContext<CartContextType | undefined>(undefined);
const CART_KEY = "foodieflow-cart";
const CART_EVENT = "foodieflow-cart-change";

type PersistedCart = {
  restaurantId: string | null;
  restaurantName: string | null;
  items: CartItem[];
};

const EMPTY_CART: PersistedCart = {
  restaurantId: null,
  restaurantName: null,
  items: [],
};

let cachedRaw: string | null | undefined;
let cachedSnapshot: PersistedCart = EMPTY_CART;

function parseCart(raw: string | null): PersistedCart {
  if (!raw) {
    return EMPTY_CART;
  }
  try {
    const parsed = JSON.parse(raw) as Partial<PersistedCart> | CartItem[];
    if (Array.isArray(parsed)) {
      return { restaurantId: null, restaurantName: null, items: parsed };
    }
    return {
      restaurantId: parsed.restaurantId ?? null,
      restaurantName: parsed.restaurantName ?? null,
      items: Array.isArray(parsed.items)
        ? parsed.items.filter(
            (item) =>
              item &&
              typeof item.id === "string" &&
              typeof item.name === "string" &&
              typeof item.priceInCents === "number" &&
              typeof item.quantity === "number" &&
              item.quantity > 0,
          )
        : [],
    };
  } catch (e) {
    console.error("Failed to parse cart from localStorage", e);
    return EMPTY_CART;
  }
}

function getCartSnapshot(): PersistedCart {
  if (typeof window === "undefined") {
    return EMPTY_CART;
  }
  const raw = localStorage.getItem(CART_KEY);
  if (raw === cachedRaw) {
    return cachedSnapshot;
  }
  cachedRaw = raw;
  cachedSnapshot = parseCart(raw);
  return cachedSnapshot;
}

function getCartServerSnapshot(): PersistedCart {
  return EMPTY_CART;
}

function subscribeCart(callback: () => void) {
  window.addEventListener("storage", callback);
  window.addEventListener(CART_EVENT, callback);
  return () => {
    window.removeEventListener("storage", callback);
    window.removeEventListener(CART_EVENT, callback);
  };
}

function persistCart(next: PersistedCart) {
  if (next.items.length === 0) {
    localStorage.removeItem(CART_KEY);
    cachedRaw = null;
    cachedSnapshot = EMPTY_CART;
    window.dispatchEvent(new Event(CART_EVENT));
    return;
  }
  const json = JSON.stringify(next);
  localStorage.setItem(CART_KEY, json);
  cachedRaw = json;
  cachedSnapshot = next;
  window.dispatchEvent(new Event(CART_EVENT));
}

export function resetCartCacheForTest() {
  cachedRaw = undefined;
  cachedSnapshot = EMPTY_CART;
}

export function CartProvider({ children }: { children: ReactNode }) {
  const cart = useSyncExternalStore(
    subscribeCart,
    getCartSnapshot,
    getCartServerSnapshot,
  );

  const addItem: CartContextType["addItem"] = (
    newItem,
    nextRestaurantId,
    options,
  ) => {
    const current = getCartSnapshot();
    const isDifferentRestaurant =
      current.restaurantId !== null &&
      current.restaurantId !== nextRestaurantId &&
      current.items.length > 0;

    if (isDifferentRestaurant && !options?.replace) {
      return "conflict";
    }

    if (isDifferentRestaurant && options?.replace) {
      persistCart({
        restaurantId: nextRestaurantId,
        restaurantName: options.restaurantName ?? null,
        items: [{ ...newItem, quantity: 1 }],
      });
      return "added";
    }

    const existing = current.items.find((item) => item.id === newItem.id);
    if (existing && existing.quantity >= MAX_CART_ITEM_QUANTITY) {
      return "max_quantity";
    }

    const nextItems = existing
      ? current.items.map((item) =>
          item.id === newItem.id
            ? { ...item, quantity: Math.min(MAX_CART_ITEM_QUANTITY, item.quantity + 1) }
            : item,
        )
      : [...current.items, { ...newItem, quantity: 1 }];

    persistCart({
      restaurantId: nextRestaurantId,
      restaurantName: options?.restaurantName ?? current.restaurantName ?? null,
      items: nextItems,
    });
    return "added";
  };

  const decrementItem = (id: string) => {
    const current = getCartSnapshot();
    const nextItems = current.items
      .map((item) =>
        item.id === id ? { ...item, quantity: item.quantity - 1 } : item,
      )
      .filter((item) => item.quantity > 0);
    persistCart({
      restaurantId: nextItems.length === 0 ? null : current.restaurantId,
      restaurantName: nextItems.length === 0 ? null : current.restaurantName,
      items: nextItems,
    });
  };

  const setItemQuantity = (id: string, quantity: number) => {
    const current = getCartSnapshot();
    const clamped = Math.max(0, Math.min(MAX_CART_ITEM_QUANTITY, Math.floor(quantity)));
    const nextItems =
      clamped === 0
        ? current.items.filter((item) => item.id !== id)
        : current.items.map((item) =>
            item.id === id ? { ...item, quantity: clamped } : item,
          );
    persistCart({
      restaurantId: nextItems.length === 0 ? null : current.restaurantId,
      restaurantName: nextItems.length === 0 ? null : current.restaurantName,
      items: nextItems,
    });
  };

  const removeItem = (id: string) => {
    const current = getCartSnapshot();
    const nextItems = current.items.filter((item) => item.id !== id);
    persistCart({
      restaurantId: nextItems.length === 0 ? null : current.restaurantId,
      restaurantName: nextItems.length === 0 ? null : current.restaurantName,
      items: nextItems,
    });
  };

  const clearCart = () => {
    localStorage.removeItem(CART_KEY);
    cachedRaw = null;
    cachedSnapshot = EMPTY_CART;
    window.dispatchEvent(new Event(CART_EVENT));
  };

  const totalInCents = cart.items.reduce(
    (sum, item) => sum + item.priceInCents * item.quantity,
    0,
  );
  const totalQuantity = cart.items.reduce((sum, item) => sum + item.quantity, 0);

  return (
    <CartContext.Provider
      value={{
        restaurantId: cart.restaurantId,
        restaurantName: cart.restaurantName,
        items: cart.items,
        addItem,
        decrementItem,
        setItemQuantity,
        removeItem,
        clearCart,
        totalInCents,
        totalQuantity,
      }}
    >
      {children}
    </CartContext.Provider>
  );
}

export function useCart() {
  const context = useContext(CartContext);
  if (!context) throw new Error("useCart must be used within a CartProvider");
  return context;
}
