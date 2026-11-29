"use client";

import { createContext, useContext, useState, useEffect, ReactNode } from "react";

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

type PersistedCart = {
  restaurantId: string | null;
  items: CartItem[];
};

export function CartProvider({ children }: { children: ReactNode }) {
  const [restaurantId, setRestaurantId] = useState<string | null>(null);
  const [items, setItems] = useState<CartItem[]>([]);
  const [isHydrated, setIsHydrated] = useState(false);

  useEffect(() => {
    const savedCart = localStorage.getItem(CART_KEY);
    if (savedCart) {
      try {
        const parsed = JSON.parse(savedCart) as PersistedCart | CartItem[];
        if (Array.isArray(parsed)) {
          setItems(parsed);
        } else {
          setRestaurantId(parsed.restaurantId ?? null);
          setItems(parsed.items ?? []);
        }
      } catch (e) {
        console.error("Failed to parse cart from localStorage", e);
      }
    }
    setIsHydrated(true);
  }, []);

  useEffect(() => {
    if (isHydrated) {
      localStorage.setItem(CART_KEY, JSON.stringify({ restaurantId, items }));
    }
  }, [items, restaurantId, isHydrated]);

  const addItem = (newItem: Omit<CartItem, "quantity">, nextRestaurantId: string) => {
    setRestaurantId((currentRestaurantId) => {
      if (currentRestaurantId && currentRestaurantId !== nextRestaurantId) {
        setItems([{ ...newItem, quantity: 1 }]);
        return nextRestaurantId;
      }
      setItems((prev) => {
        const existing = prev.find((item) => item.id === newItem.id);
        if (existing) {
          return prev.map((item) =>
            item.id === newItem.id ? { ...item, quantity: item.quantity + 1 } : item
          );
        }
        return [...prev, { ...newItem, quantity: 1 }];
      });
      return nextRestaurantId;
    });
  };

  const removeItem = (id: string) => {
    setItems((prev) => {
      const next = prev.filter((item) => item.id !== id);
      if (next.length === 0) {
        setRestaurantId(null);
      }
      return next;
    });
  };

  const clearCart = () => {
    setItems([]);
    setRestaurantId(null);
  };

  const totalInCents = items.reduce((sum, item) => sum + item.priceInCents * item.quantity, 0);

  if (!isHydrated) {
    return null;
  }

  return (
    <CartContext.Provider value={{ restaurantId, items, addItem, removeItem, clearCart, totalInCents }}>
      {children}
    </CartContext.Provider>
  );
}

export function useCart() {
  const context = useContext(CartContext);
  if (!context) throw new Error("useCart must be used within a CartProvider");
  return context;
}
