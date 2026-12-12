"use client";

import { useCallback, useEffect, useRef, useState, useSyncExternalStore } from "react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import {
  Bell,
  ChevronDown,
  LogOut,
  Menu,
  ShoppingBag,
  User as UserIcon,
  UtensilsCrossed,
  X,
} from "lucide-react";
import {
  fetchMe,
  fetchNotifications,
  fetchUnreadNotificationCount,
  markNotificationRead,
  type NotificationItem,
  type UserMeResponse,
} from "@/lib/api";
import { getToken, removeToken } from "@/lib/auth";
import { useCart } from "@/context/CartContext";
import { Badge } from "@/components/ui/badge";

function subscribeAuth(callback: () => void) {
  window.addEventListener("storage", callback);
  window.addEventListener("auth-change", callback);
  return () => {
    window.removeEventListener("storage", callback);
    window.removeEventListener("auth-change", callback);
  };
}

function getAuthSnapshot(): boolean {
  return Boolean(getToken());
}

function getAuthServerSnapshot(): boolean {
  return false;
}

type NavItem = {
  href: string;
  label: string;
};

function getRoleNavItems(role: string | undefined): NavItem[] {
  switch (role) {
    case "RESTAURANT_OWNER":
      return [
        { href: "/owner", label: "Owner Dashboard" },
        { href: "/owner/orders", label: "Order Board" },
      ];
    case "DRIVER":
      return [{ href: "/driver", label: "Driver Hub" }];
    case "ADMIN":
      return [{ href: "/admin", label: "Admin Console" }];
    case "CUSTOMER":
      return [
        { href: "/", label: "Browse" },
        { href: "/profile/orders", label: "Orders" },
        { href: "/partner/restaurant", label: "Partner" },
        { href: "/partner/driver", label: "Drive" },
      ];
    default:
      return [{ href: "/", label: "Browse" }];
  }
}

type OpenMenuKind = "bell" | "profile" | "mobile" | null;

export default function Navbar() {
  const pathname = usePathname();
  const router = useRouter();
  const [hydrated, setHydrated] = useState(false);
  useEffect(() => {
    let cancelled = false;
    void Promise.resolve().then(() => {
      if (!cancelled) setHydrated(true);
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const authStoreValue = useSyncExternalStore(
    subscribeAuth,
    getAuthSnapshot,
    getAuthServerSnapshot,
  );
  const isLoggedIn = hydrated && authStoreValue;
  const { restaurantId, totalQuantity } = useCart();

  const [me, setMe] = useState<UserMeResponse | null>(null);
  const [unreadCount, setUnreadCount] = useState(0);
  const [menuState, setMenuState] = useState<{ kind: OpenMenuKind; path: string }>({
    kind: null,
    path: "",
  });
  const [recentNotifications, setRecentNotifications] = useState<NotificationItem[]>([]);
  const [loadingBell, setLoadingBell] = useState(false);

  const bellRef = useRef<HTMLDivElement | null>(null);
  const profileRef = useRef<HTMLDivElement | null>(null);

  const activeMenu = isLoggedIn
    ? menuState.path === pathname
      ? menuState.kind
      : null
    : menuState.path === pathname && menuState.kind === "mobile"
      ? "mobile"
      : null;

  const bellOpen = activeMenu === "bell";
  const profileOpen = activeMenu === "profile";
  const mobileOpen = activeMenu === "mobile";

  const closeMenus = useCallback(() => {
    setMenuState({ kind: null, path: pathname });
  }, [pathname]);

  const toggleMenu = (kind: Exclude<OpenMenuKind, null>) => {
    setMenuState((prev) => ({
      kind: prev.path === pathname && prev.kind === kind ? null : kind,
      path: pathname,
    }));
  };

  const refreshProfile = useCallback(async () => {
    if (!getToken()) return;
    try {
      const profile = await fetchMe();
      setMe(profile);
    } catch {
      setMe(null);
    }
  }, []);

  const refreshUnreadCount = useCallback(async () => {
    if (!getToken()) return;
    try {
      const res = await fetchUnreadNotificationCount();
      setUnreadCount(res.count);
    } catch {
      // Ignore transient polling failures
    }
  }, []);

  useEffect(() => {
    if (!isLoggedIn) {
      return;
    }

    let cancelled = false;
    void fetchMe()
      .then((profile) => {
        if (!cancelled) setMe(profile);
      })
      .catch(() => {
        if (!cancelled) setMe(null);
      });

    void fetchUnreadNotificationCount()
      .then((res) => {
        if (!cancelled) setUnreadCount(res.count);
      })
      .catch(() => {});

    const handleNotificationsChange = () => {
      void refreshUnreadCount();
    };
    window.addEventListener("notifications-change", handleNotificationsChange);

    const intervalId = window.setInterval(() => {
      if (document.visibilityState !== "hidden") {
        void refreshUnreadCount();
      }
    }, 30_000);

    const handleVisibilityChange = () => {
      if (document.visibilityState === "visible") {
        void refreshUnreadCount();
      }
    };
    document.addEventListener("visibilitychange", handleVisibilityChange);

    return () => {
      cancelled = true;
      window.removeEventListener("notifications-change", handleNotificationsChange);
      document.removeEventListener("visibilitychange", handleVisibilityChange);
      window.clearInterval(intervalId);
    };
  }, [isLoggedIn, refreshProfile, refreshUnreadCount]);

  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        closeMenus();
      }
    };
    const handlePointerDown = (event: MouseEvent) => {
      const target = event.target as Node;
      if (bellRef.current && !bellRef.current.contains(target)) {
        setMenuState((prev) => (prev.kind === "bell" ? { kind: null, path: pathname } : prev));
      }
      if (profileRef.current && !profileRef.current.contains(target)) {
        setMenuState((prev) =>
          prev.kind === "profile" ? { kind: null, path: pathname } : prev,
        );
      }
    };
    document.addEventListener("keydown", handleKeyDown);
    document.addEventListener("mousedown", handlePointerDown);
    return () => {
      document.removeEventListener("keydown", handleKeyDown);
      document.removeEventListener("mousedown", handlePointerDown);
    };
  }, [closeMenus, pathname]);

  const toggleBell = async () => {
    const nextOpen = !bellOpen;
    toggleMenu("bell");
    if (nextOpen) {
      setLoadingBell(true);
      try {
        const res = await fetchNotifications(false, 0, 5);
        setRecentNotifications(res.content);
      } catch {
        setRecentNotifications([]);
      } finally {
        setLoadingBell(false);
      }
    }
  };

  const handleMarkOneRead = async (id: string) => {
    try {
      await markNotificationRead(id);
      setRecentNotifications((prev) =>
        prev.map((item) => (item.id === id ? { ...item, read: true } : item)),
      );
      void refreshUnreadCount();
    } catch {
      // Errors handled centrally
    }
  };

  const handleLogout = () => {
    removeToken();
    setMe(null);
    setUnreadCount(0);
    closeMenus();
    router.push("/");
  };

  const activeMe = isLoggedIn ? me : null;
  const effectiveUnreadCount = isLoggedIn ? unreadCount : 0;
  const navItems = getRoleNavItems(activeMe?.role);
  const firstName = activeMe?.fullName?.trim().split(/\s+/)[0] || "Account";

  return (
    <header className="sticky top-0 z-40 border-b border-[var(--border-subtle)] bg-[var(--surface)]/95 backdrop-blur">
      <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-2 px-4 sm:px-6">
        <div className="flex min-w-0 items-center gap-6">
          <Link
            href="/"
            className="inline-flex min-h-[44px] items-center gap-2 text-lg font-bold tracking-tight text-[var(--foreground)]"
          >
            <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-[var(--radius-md)] bg-[var(--accent)] text-[var(--accent-foreground)]">
              <UtensilsCrossed className="h-5 w-5" aria-hidden="true" />
            </span>
            <span className="truncate">FoodieFlow</span>
          </Link>

          <nav aria-label="Primary" className="hidden items-center gap-1 md:flex">
            {navItems.map((item) => {
              const active =
                item.href === "/" ? pathname === "/" : pathname.startsWith(item.href);
              return (
                <Link
                  key={item.href}
                  href={item.href}
                  aria-current={active ? "page" : undefined}
                  className={`inline-flex min-h-[44px] items-center rounded-[var(--radius-md)] px-3 text-sm font-medium transition-colors ${
                    active
                      ? "bg-[var(--accent-soft)] text-[var(--accent-soft-text)]"
                      : "text-[var(--muted)] hover:bg-[var(--surface-muted)] hover:text-[var(--foreground)]"
                  }`}
                >
                  {item.label}
                </Link>
              );
            })}
          </nav>
        </div>

        <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">
          {hydrated && restaurantId && totalQuantity > 0 && (
            <Link
              href={`/restaurants/${restaurantId}`}
              aria-label={`Open cart with ${totalQuantity} items`}
              className="inline-flex min-h-[44px] items-center gap-1.5 rounded-[var(--radius-md)] border border-[var(--border)] bg-[var(--surface)] px-3 text-sm font-semibold text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
            >
              <ShoppingBag className="h-4 w-4 text-[var(--accent)]" aria-hidden="true" />
              <span>{totalQuantity}</span>
            </Link>
          )}

          {isLoggedIn ? (
            <>
              <div className="relative" ref={bellRef}>
                <button
                  type="button"
                  onClick={() => void toggleBell()}
                  aria-label="Notifications"
                  aria-expanded={bellOpen}
                  aria-haspopup="true"
                  className="relative inline-flex h-11 w-11 items-center justify-center rounded-[var(--radius-md)] border border-[var(--border)] bg-[var(--surface)] text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
                >
                  <Bell className="h-5 w-5" aria-hidden="true" />
                  {effectiveUnreadCount > 0 && (
                    <span
                      data-testid="unread-badge"
                      className="absolute -top-1 -right-1 flex h-5 min-w-[20px] items-center justify-center rounded-full bg-[var(--accent)] px-1 text-[11px] font-bold text-[var(--accent-foreground)]"
                    >
                      {effectiveUnreadCount > 99 ? "99+" : effectiveUnreadCount}
                    </span>
                  )}
                </button>

                {bellOpen && (
                  <div
                    role="region"
                    aria-label="Recent notifications"
                    className="absolute right-0 mt-2 w-80 max-w-[calc(100vw-2rem)] rounded-[var(--radius-lg)] border border-[var(--border)] bg-[var(--surface)] p-3 shadow-[var(--shadow-md)]"
                  >
                    <div className="mb-2 flex items-center justify-between">
                      <span className="text-sm font-semibold text-[var(--foreground)]">
                        Notifications
                      </span>
                      <Link
                        href="/notifications"
                        onClick={closeMenus}
                        className="text-xs font-semibold text-[var(--accent-soft-text)] hover:underline"
                      >
                        View all
                      </Link>
                    </div>
                    {loadingBell ? (
                      <p className="py-4 text-center text-xs text-[var(--muted)]">
                        Loading notifications...
                      </p>
                    ) : recentNotifications.length === 0 ? (
                      <p className="py-4 text-center text-xs text-[var(--muted)]">
                        No notifications yet.
                      </p>
                    ) : (
                      <ul className="max-h-72 space-y-2 overflow-y-auto">
                        {recentNotifications.map((item) => (
                          <li
                            key={item.id}
                            className={`rounded-[var(--radius-md)] border p-2.5 text-xs ${
                              item.read
                                ? "border-[var(--border-subtle)] bg-[var(--surface)]"
                                : "border-[var(--accent)]/30 bg-[var(--accent-soft)]"
                            }`}
                          >
                            <p className="font-semibold text-[var(--foreground)]">
                              {item.title}
                            </p>
                            <p className="mt-0.5 text-[var(--muted)]">{item.body}</p>
                            {!item.read && (
                              <button
                                type="button"
                                onClick={() => void handleMarkOneRead(item.id)}
                                className="mt-1.5 font-semibold text-[var(--accent-soft-text)] hover:underline"
                              >
                                Mark read
                              </button>
                            )}
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>
                )}
              </div>

              <div className="relative hidden md:block" ref={profileRef}>
                <button
                  type="button"
                  onClick={() => toggleMenu("profile")}
                  aria-expanded={profileOpen}
                  aria-haspopup="menu"
                  className="inline-flex min-h-[44px] items-center gap-2 rounded-[var(--radius-md)] border border-[var(--border)] bg-[var(--surface)] px-3 text-sm font-medium text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
                >
                  <UserIcon className="h-4 w-4 text-[var(--muted)]" aria-hidden="true" />
                  <span className="max-w-[120px] truncate">{firstName}</span>
                  <ChevronDown className="h-4 w-4 text-[var(--muted)]" aria-hidden="true" />
                </button>

                {profileOpen && (
                  <div
                    role="menu"
                    className="absolute right-0 mt-2 w-60 rounded-[var(--radius-lg)] border border-[var(--border)] bg-[var(--surface)] p-2 shadow-[var(--shadow-md)]"
                  >
                    {activeMe && (
                      <div className="mb-2 border-b border-[var(--border-subtle)] px-2 pb-2">
                        <p className="truncate text-sm font-semibold text-[var(--foreground)]">
                          {activeMe.fullName}
                        </p>
                        <p className="truncate text-xs text-[var(--muted)]">{activeMe.email}</p>
                        <Badge variant="accent" className="mt-1.5">
                          {activeMe.role}
                        </Badge>
                      </div>
                    )}
                    <Link
                      role="menuitem"
                      href="/notifications"
                      onClick={closeMenus}
                      className="flex min-h-[40px] items-center rounded-[var(--radius-md)] px-2.5 text-sm text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
                    >
                      Notifications
                    </Link>
                    {activeMe?.role === "CUSTOMER" && (
                      <Link
                        role="menuitem"
                        href="/profile/orders"
                        onClick={closeMenus}
                        className="flex min-h-[40px] items-center rounded-[var(--radius-md)] px-2.5 text-sm text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
                      >
                        Order History
                      </Link>
                    )}
                    <button
                      role="menuitem"
                      type="button"
                      onClick={handleLogout}
                      className="mt-1 flex min-h-[40px] w-full items-center gap-2 rounded-[var(--radius-md)] px-2.5 text-left text-sm font-medium text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
                    >
                      <LogOut className="h-4 w-4" aria-hidden="true" />
                      Sign out
                    </button>
                  </div>
                )}
              </div>
            </>
          ) : (
            <div className="hidden items-center gap-2 md:flex">
              <Link
                href="/login"
                className="inline-flex min-h-[44px] items-center rounded-[var(--radius-md)] border border-[var(--border)] bg-[var(--surface)] px-3.5 text-sm font-medium text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
              >
                Sign in
              </Link>
              <Link
                href="/register"
                className="inline-flex min-h-[44px] items-center rounded-[var(--radius-md)] bg-[var(--accent)] px-3.5 text-sm font-medium text-[var(--accent-foreground)] hover:bg-[var(--accent-hover)]"
              >
                Sign up
              </Link>
            </div>
          )}

          <button
            type="button"
            onClick={() => toggleMenu("mobile")}
            aria-label={mobileOpen ? "Close navigation menu" : "Open navigation menu"}
            aria-expanded={mobileOpen}
            aria-controls="mobile-nav-panel"
            className="inline-flex h-11 w-11 items-center justify-center rounded-[var(--radius-md)] border border-[var(--border)] bg-[var(--surface)] text-[var(--foreground)] hover:bg-[var(--surface-muted)] md:hidden"
          >
            {mobileOpen ? (
              <X className="h-5 w-5" aria-hidden="true" />
            ) : (
              <Menu className="h-5 w-5" aria-hidden="true" />
            )}
          </button>
        </div>
      </div>

      {mobileOpen && (
        <div
          id="mobile-nav-panel"
          className="border-t border-[var(--border-subtle)] bg-[var(--surface)] px-4 py-4 md:hidden"
        >
          <nav aria-label="Mobile navigation" className="space-y-1">
            {navItems.map((item) => {
              const active =
                item.href === "/" ? pathname === "/" : pathname.startsWith(item.href);
              return (
                <Link
                  key={item.href}
                  href={item.href}
                  aria-current={active ? "page" : undefined}
                  onClick={closeMenus}
                  className={`flex min-h-[44px] items-center rounded-[var(--radius-md)] px-3 text-sm font-medium ${
                    active
                      ? "bg-[var(--accent-soft)] text-[var(--accent-soft-text)]"
                      : "text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
                  }`}
                >
                  {item.label}
                </Link>
              );
            })}
            {isLoggedIn ? (
              <>
                <Link
                  href="/notifications"
                  onClick={closeMenus}
                  className="flex min-h-[44px] items-center rounded-[var(--radius-md)] px-3 text-sm font-medium text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
                >
                  Notifications
                </Link>
                {activeMe && (
                  <div className="mt-2 rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] px-3 py-2 text-xs">
                    <p className="font-semibold text-[var(--foreground)]">{activeMe.fullName}</p>
                    <p className="text-[var(--muted)]">{activeMe.role}</p>
                  </div>
                )}
                <button
                  type="button"
                  onClick={handleLogout}
                  className="mt-2 flex min-h-[44px] w-full items-center gap-2 rounded-[var(--radius-md)] px-3 text-left text-sm font-medium text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
                >
                  <LogOut className="h-4 w-4" aria-hidden="true" />
                  Sign out
                </button>
              </>
            ) : (
              <div className="flex flex-col gap-2 pt-2">
                <Link
                  href="/login"
                  onClick={closeMenus}
                  className="flex min-h-[44px] items-center justify-center rounded-[var(--radius-md)] border border-[var(--border)] bg-[var(--surface)] px-4 text-sm font-medium text-[var(--foreground)]"
                >
                  Sign in
                </Link>
                <Link
                  href="/register"
                  onClick={closeMenus}
                  className="flex min-h-[44px] items-center justify-center rounded-[var(--radius-md)] bg-[var(--accent)] px-4 text-sm font-medium text-[var(--accent-foreground)]"
                >
                  Create account
                </Link>
              </div>
            )}
          </nav>
        </div>
      )}
    </header>
  );
}
