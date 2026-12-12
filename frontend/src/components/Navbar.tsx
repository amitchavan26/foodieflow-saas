"use client";

import { useEffect, useState, useSyncExternalStore } from "react";
import Link from "next/link";
import { LogOut, ShoppingBag, Package, Store, Bike, Shield } from "lucide-react";
import { usePathname, useRouter } from "next/navigation";
import { useCart } from "@/context/CartContext";
import { fetchMe, type UserMeResponse } from "@/lib/api";
import { getToken, removeToken } from "@/lib/auth";

const emptySubscribe = () => () => {};

function subscribeAuth(callback: () => void) {
  window.addEventListener("storage", callback);
  window.addEventListener("auth-change", callback);
  return () => {
    window.removeEventListener("storage", callback);
    window.removeEventListener("auth-change", callback);
  };
}

function getAuthSnapshot() {
  return getToken();
}

export default function Navbar() {
  const router = useRouter();
  const pathname = usePathname();
  const { items, clearCart, totalInCents } = useCart();

  const isHydrated = useSyncExternalStore(emptySubscribe, () => true, () => false);
  const token = useSyncExternalStore(subscribeAuth, getAuthSnapshot, () => null);
  const isLoggedIn = Boolean(token);
  const [meState, setMeState] = useState<{ token: string; user: UserMeResponse } | null>(null);

  useEffect(() => {
    if (!token) {
      return;
    }
    let cancelled = false;
    fetchMe()
      .then((profile) => {
        if (!cancelled) {
          setMeState({ token, user: profile });
        }
      })
      .catch(() => {
        // 401 is handled in api.ts; ignore transient errors in navbar
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  const activeUser = token && meState?.token === token ? meState.user : null;

  const handleLogout = () => {
    removeToken();
    clearCart();
    setMeState(null);
    router.push("/login");
  };

  if (pathname.startsWith("/login") || pathname.startsWith("/register")) {
    return null;
  }

  return (
    <header className="sticky top-0 z-40 border-b border-gray-200 bg-white/95 backdrop-blur">
      <div className="mx-auto flex max-w-6xl items-center justify-between px-4 py-3">
        <Link href="/" className="flex items-center gap-2">
          <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-orange-600 text-white">
            <ShoppingBag className="h-5 w-5" />
          </span>
          <span className="text-xl font-bold tracking-tight text-gray-900">
            Foodie<span className="text-orange-600">Flow</span>
          </span>
        </Link>

        <nav className="flex items-center gap-3 text-sm">
          {!isHydrated ? (
            <span className="h-8 w-24 animate-pulse rounded-md bg-gray-100" />
          ) : isLoggedIn ? (
            <>
              {activeUser?.role === "RESTAURANT_OWNER" ? (
                <>
                  <Link
                    href="/owner/orders"
                    className="flex items-center gap-2 whitespace-nowrap rounded-md bg-orange-600 px-3 py-2 font-medium text-white hover:bg-orange-700"
                  >
                    <Package className="h-4 w-4" />
                    Order Board
                  </Link>
                  <Link
                    href="/owner"
                    className="flex items-center gap-2 whitespace-nowrap rounded-md bg-orange-50 px-3 py-2 font-medium text-orange-700 hover:bg-orange-100"
                  >
                    <Store className="h-4 w-4" />
                    Owner Dashboard
                  </Link>
                </>
              ) : activeUser?.role === "ADMIN" ? (
                <Link
                  href="/admin"
                  className="flex items-center gap-2 whitespace-nowrap rounded-md bg-orange-600 px-3 py-2 font-medium text-white hover:bg-orange-700"
                >
                  <Shield className="h-4 w-4" />
                  Admin Console
                </Link>
              ) : activeUser?.role === "DRIVER" ? (
                <Link
                  href="/driver"
                  className="flex items-center gap-2 whitespace-nowrap rounded-md bg-orange-600 px-3 py-2 font-medium text-white hover:bg-orange-700"
                >
                  <Bike className="h-4 w-4" />
                  Driver Dashboard
                </Link>
              ) : (
                <>
                  <Link
                    href="/profile/orders"
                    className="flex items-center gap-2 whitespace-nowrap rounded-md px-3 py-2 font-medium text-gray-700 hover:bg-gray-50"
                  >
                    <Package className="h-4 w-4" />
                    My orders
                  </Link>
                  {activeUser?.role === "CUSTOMER" && (
                    <>
                      <Link
                        href="/partner/restaurant"
                        className="hidden items-center gap-1.5 whitespace-nowrap rounded-md px-3 py-2 font-medium text-gray-700 hover:bg-gray-50 sm:flex"
                      >
                        <Store className="h-4 w-4" />
                        Partner with us
                      </Link>
                      <Link
                        href="/partner/driver"
                        className="hidden items-center gap-1.5 whitespace-nowrap rounded-md px-3 py-2 font-medium text-gray-700 hover:bg-gray-50 md:flex"
                      >
                        <Bike className="h-4 w-4" />
                        Deliver with us
                      </Link>
                    </>
                  )}
                  <span className="hidden whitespace-nowrap rounded-full bg-orange-50 px-3 py-1 text-orange-700 sm:inline">
                    {items.length > 0
                      ? `${items.length} in cart · ₹${(totalInCents / 100).toFixed(2)}`
                      : "Cart is empty"}
                  </span>
                </>
              )}
              <button
                onClick={handleLogout}
                className="flex items-center gap-2 rounded-md border border-gray-300 px-3 py-2 font-medium text-gray-700 transition hover:bg-gray-50"
              >
                <LogOut className="h-4 w-4" />
                Logout
              </button>
            </>
          ) : (
            <>
              <Link
                href="/login"
                className="rounded-md px-3 py-2 font-medium text-gray-700 hover:bg-gray-50"
              >
                Login
              </Link>
              <Link
                href="/register"
                className="rounded-md bg-orange-600 px-4 py-2 font-semibold text-white transition hover:bg-orange-700"
              >
                Sign up
              </Link>
            </>
          )}
        </nav>
      </div>
    </header>
  );
}
