"use client";

import { createContext, useContext, useSyncExternalStore, ReactNode } from "react";

export type CartItem = {
  id: string;
  name: string;
  priceInCents: number;
  quantity: number;
};

type CartContextType = {
  restaurantId: string | null;
  items: CartItem[];
  addItem: (item: Omit<CartItem, "quantity">, restaurantId: string) => void;
  removeItem: (id: string) => void;
  clearCart: () => void;
  totalInCents: number;
};

const CartContext = createContext<CartContextType | undefined>(undefined);
const CART_KEY = "foodieflow-cart";
const CART_EVENT = "foodieflow-cart-change";

type PersistedCart = {
  restaurantId: string | null;
  items: CartItem[];
};

const EMPTY_CART: PersistedCart = { restaurantId: null, items: [] };

let cachedRaw: string | null | undefined;
let cachedSnapshot: PersistedCart = EMPTY_CART;

function parseCart(raw: string | null): PersistedCart {
  if (!raw) {
    return EMPTY_CART;
  }
  try {
    const parsed = JSON.parse(raw) as PersistedCart | CartItem[];
    if (Array.isArray(parsed)) {
      return { restaurantId: null, items: parsed };
    }
    return {
      restaurantId: parsed.restaurantId ?? null,
      items: Array.isArray(parsed.items) ? parsed.items : [],
    };
  } catch (e) {
    console.error("Failed to parse cart from localStorage", e);
    return EMPTY_CART;
  }
}

function getCartSnapshot(): PersistedCart {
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
  const json = JSON.stringify(next);
  localStorage.setItem(CART_KEY, json);
  cachedRaw = json;
  cachedSnapshot = next;
  window.dispatchEvent(new Event(CART_EVENT));
}

export function CartProvider({ children }: { children: ReactNode }) {
  const cart = useSyncExternalStore(subscribeCart, getCartSnapshot, getCartServerSnapshot);

  const addItem = (newItem: Omit<CartItem, "quantity">, nextRestaurantId: string) => {
    const current = getCartSnapshot();
    if (current.restaurantId && current.restaurantId !== nextRestaurantId) {
      persistCart({ restaurantId: nextRestaurantId, items: [{ ...newItem, quantity: 1 }] });
      return;
    }
    const existing = current.items.find((item) => item.id === newItem.id);
    const nextItems = existing
      ? current.items.map((item) =>
          item.id === newItem.id ? { ...item, quantity: item.quantity + 1 } : item
        )
      : [...current.items, { ...newItem, quantity: 1 }];
    persistCart({ restaurantId: nextRestaurantId, items: nextItems });
  };

  const removeItem = (id: string) => {
    const current = getCartSnapshot();
    const nextItems = current.items.filter((item) => item.id !== id);
    persistCart({
      restaurantId: nextItems.length === 0 ? null : current.restaurantId,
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
    0
  );

  return (
    <CartContext.Provider
      value={{
        restaurantId: cart.restaurantId,
        items: cart.items,
        addItem,
        removeItem,
        clearCart,
        totalInCents,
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
