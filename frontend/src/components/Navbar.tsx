"use client";

import { useEffect, useState, useSyncExternalStore } from "react";
import Link from "next/link";
import { LogOut, ShoppingBag, Package, Store, Bike, Shield, Bell } from "lucide-react";
import { usePathname, useRouter } from "next/navigation";
import { useCart } from "@/context/CartContext";
import {
  fetchMe,
  fetchNotifications,
  fetchUnreadNotificationCount,
  markAllNotificationsRead,
  markNotificationRead,
  type NotificationItem,
  type UserMeResponse,
} from "@/lib/api";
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
  const [unreadState, setUnreadState] = useState<{ token: string; count: number } | null>(null);
  const [bellOpen, setBellOpen] = useState(false);
  const [recentNotifs, setRecentNotifs] = useState<NotificationItem[]>([]);
  const [loadingNotifs, setLoadingNotifs] = useState(false);
  const [notifError, setNotifError] = useState<string | null>(null);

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

  useEffect(() => {
    if (!token) {
      return;
    }
    let cancelled = false;
    const pollUnread = () => {
      if (document.visibilityState === "hidden") {
        return;
      }
      fetchUnreadNotificationCount()
        .then((res) => {
          if (!cancelled) {
            setUnreadState({ token, count: res.count });
          }
        })
        .catch(() => {
          // Ignore transient polling failures
        });
    };

    pollUnread();
    const intervalId = window.setInterval(pollUnread, 30_000);
    const onVisibility = () => {
      if (document.visibilityState === "visible") {
        pollUnread();
      }
    };
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("notifications-change", pollUnread);

    return () => {
      cancelled = true;
      window.clearInterval(intervalId);
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("notifications-change", pollUnread);
    };
  }, [token]);

  const activeUser = token && meState?.token === token ? meState.user : null;
  const unreadCount = token && unreadState?.token === token ? unreadState.count : 0;

  const toggleBell = async () => {
    const nextOpen = !bellOpen;
    setBellOpen(nextOpen);
    if (!nextOpen || !token) return;
    setLoadingNotifs(true);
    setNotifError(null);
    try {
      const [listRes, countRes] = await Promise.all([
        fetchNotifications(false, 0, 5),
        fetchUnreadNotificationCount(),
      ]);
      setRecentNotifs(listRes.content);
      setUnreadState({ token, count: countRes.count });
    } catch (err) {
      setNotifError(err instanceof Error ? err.message : "Failed to load notifications");
    } finally {
      setLoadingNotifs(false);
    }
  };

  const handleMarkOneRead = async (id: string) => {
    if (!token) return;
    try {
      const updated = await markNotificationRead(id);
      setRecentNotifs((prev) => prev.map((n) => (n.id === id ? updated : n)));
      const countRes = await fetchUnreadNotificationCount();
      setUnreadState({ token, count: countRes.count });
    } catch (err) {
      setNotifError(err instanceof Error ? err.message : "Failed to mark read");
    }
  };

  const handleMarkAllRead = async () => {
    if (!token) return;
    try {
      await markAllNotificationsRead();
      setRecentNotifs((prev) => prev.map((n) => ({ ...n, read: true })));
      setUnreadState({ token, count: 0 });
    } catch (err) {
      setNotifError(err instanceof Error ? err.message : "Failed to mark all read");
    }
  };

  const handleLogout = () => {
    removeToken();
    clearCart();
    setMeState(null);
    setUnreadState(null);
    setBellOpen(false);
    setRecentNotifs([]);
    router.push("/login");
  };

  if (pathname.startsWith("/login") || pathname.startsWith("/register")) {
    return null;
  }

  return (
    <header className="sticky top-0 z-40 border-b border-gray-200 bg-white/95 backdrop-blur">
      <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-2 px-4 py-3">
        <Link href="/" className="flex items-center gap-2">
          <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-orange-600 text-white">
            <ShoppingBag className="h-5 w-5" />
          </span>
          <span className="text-xl font-bold tracking-tight text-gray-900">
            Foodie<span className="text-orange-600">Flow</span>
          </span>
        </Link>

        <nav className="flex flex-wrap items-center gap-2 text-sm sm:gap-3">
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
                        className="hidden items-center gap-1.5 whitespace-nowrap rounded-md px-3 py-2 font-medium text-gray-700 hover:bg-gray-50 sm:flex"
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
              <div className="relative">
                <button
                  type="button"
                  aria-label="Notifications"
                  onClick={() => void toggleBell()}
                  className="relative flex items-center justify-center rounded-md border border-gray-200 p-2 text-gray-700 hover:bg-gray-50"
                >
                  <Bell className="h-4 w-4" />
                  {unreadCount > 0 && (
                    <span className="absolute -right-1.5 -top-1.5 flex h-5 min-w-[1.25rem] items-center justify-center rounded-full bg-orange-600 px-1 text-[11px] font-bold text-white">
                      {unreadCount > 99 ? "99+" : unreadCount}
                    </span>
                  )}
                </button>
                {bellOpen && (
                  <div className="absolute right-0 mt-2 w-80 rounded-xl border border-gray-200 bg-white p-3 shadow-lg z-50">
                    <div className="mb-2 flex items-center justify-between border-b pb-2">
                      <span className="font-semibold text-gray-900">Notifications</span>
                      {unreadCount > 0 && (
                        <button
                          type="button"
                          onClick={() => void handleMarkAllRead()}
                          className="text-xs font-medium text-orange-600 hover:underline"
                        >
                          Mark all read
                        </button>
                      )}
                    </div>
                    {loadingNotifs ? (
                      <p className="py-4 text-center text-xs text-gray-500">Loading...</p>
                    ) : notifError ? (
                      <p className="py-3 text-xs text-red-700">{notifError}</p>
                    ) : recentNotifs.length === 0 ? (
                      <p className="py-4 text-center text-xs text-gray-500">No notifications yet.</p>
                    ) : (
                      <ul className="max-h-72 space-y-2 overflow-y-auto">
                        {recentNotifs.map((n) => (
                          <li
                            key={n.id}
                            className={`rounded-lg border p-2 text-xs ${
                              n.read ? "bg-white text-gray-600" : "border-orange-200 bg-orange-50/50 text-gray-900"
                            }`}
                          >
                            <div className="flex items-start justify-between gap-2">
                              <span className="font-semibold">{n.title}</span>
                              {!n.read && (
                                <button
                                  type="button"
                                  onClick={() => void handleMarkOneRead(n.id)}
                                  className="shrink-0 text-[11px] font-medium text-orange-600 hover:underline"
                                >
                                  Mark read
                                </button>
                              )}
                            </div>
                            <p className="mt-0.5 text-gray-700">{n.body}</p>
                          </li>
                        ))}
                      </ul>
                    )}
                    <div className="mt-2 border-t pt-2 text-center">
                      <Link
                        href="/notifications"
                        onClick={() => setBellOpen(false)}
                        className="text-xs font-semibold text-orange-600 hover:underline"
                      >
                        View all notifications
                      </Link>
                    </div>
                  </div>
                )}
              </div>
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
