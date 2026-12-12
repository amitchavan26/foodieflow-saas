"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import {
  AlertCircle,
  BarChart3,
  Bike,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  ClipboardList,
  Package,
  RefreshCw,
  Shield,
  Store,
  Users,
} from "lucide-react";
import { useRouter } from "next/navigation";
import {
  ApiError,
  activateAdminUser,
  approveAdminDriver,
  approveAdminRestaurant,
  fetchAdminAuditLogs,
  fetchAdminDrivers,
  fetchAdminMetrics,
  fetchAdminOrder,
  fetchAdminOrders,
  fetchAdminRestaurants,
  fetchAdminUsers,
  fetchMe,
  forceCancelAdminOrder,
  reinstateAdminDriver,
  reinstateAdminRestaurant,
  rejectAdminRestaurant,
  releaseAdminOrderDriver,
  suspendAdminDriver,
  suspendAdminRestaurant,
  suspendAdminUser,
  type AdminAuditLog,
  type AdminDriver,
  type AdminMetrics,
  type AdminOrder,
  type AdminRestaurant,
  type AdminUser,
  type PaginatedResult,
  type UserMeResponse,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import { formatINR, formatLocalDateTime, useIsMounted } from "@/lib/format";
import { Badge, type BadgeVariant } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from "@/components/ui/card";
import { Dialog } from "@/components/ui/dialog";
import { EmptyState } from "@/components/ui/empty-state";
import { Input, Textarea } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { useToast } from "@/components/ui/toast";

type AdminTab = "restaurants" | "drivers" | "users" | "orders" | "metrics" | "audit";

type ReasonDialogState = {
  title: string;
  description: string;
  confirmLabel: string;
  requireReason: boolean;
  onConfirm: (reason: string) => Promise<void>;
};

const MAX_REASON_LENGTH = 300;

const TABS: { id: AdminTab; label: string; icon: React.ReactNode }[] = [
  { id: "restaurants", label: "Restaurants", icon: <Store className="h-4 w-4" aria-hidden="true" /> },
  { id: "drivers", label: "Drivers", icon: <Bike className="h-4 w-4" aria-hidden="true" /> },
  { id: "users", label: "Users", icon: <Users className="h-4 w-4" aria-hidden="true" /> },
  { id: "orders", label: "Orders", icon: <Package className="h-4 w-4" aria-hidden="true" /> },
  { id: "metrics", label: "Metrics", icon: <BarChart3 className="h-4 w-4" aria-hidden="true" /> },
  { id: "audit", label: "Audit Log", icon: <ClipboardList className="h-4 w-4" aria-hidden="true" /> },
];

function statusBadgeVariant(status: string): BadgeVariant {
  switch (status) {
    case "ACTIVE":
    case "ONLINE":
    case "DELIVERED":
      return "success";
    case "PENDING_APPROVAL":
    case "READY":
      return "warning";
    case "BUSY":
    case "PREPARING":
    case "OUT_FOR_DELIVERY":
      return "accent";
    case "PAID":
    case "ACCEPTED":
      return "info";
    case "REJECTED":
    case "SUSPENDED":
    case "CANCELLED":
      return "danger";
    default:
      return "neutral";
  }
}

export default function AdminConsolePage() {
  const router = useRouter();
  const mounted = useIsMounted();
  const { showToast } = useToast();

  const [authLoading, setAuthLoading] = useState(true);
  const [me, setMe] = useState<UserMeResponse | null>(null);
  const [activeTab, setActiveTab] = useState<AdminTab>("restaurants");
  const [bannerError, setBannerError] = useState<string | null>(null);
  const [bannerNotice, setBannerNotice] = useState<string | null>(null);

  const tabRefs = useRef<(HTMLButtonElement | null)[]>([]);

  // Restaurants tab state
  const [restStatus, setRestStatus] = useState("PENDING_APPROVAL");
  const [restSearch, setRestSearch] = useState("");
  const [restPage, setRestPage] = useState(0);
  const [restData, setRestData] = useState<PaginatedResult<AdminRestaurant> | null>(null);
  const [restLoading, setRestLoading] = useState(false);

  // Drivers tab state
  const [driverStatus, setDriverStatus] = useState("");
  const [driverPage, setDriverPage] = useState(0);
  const [driverData, setDriverData] = useState<PaginatedResult<AdminDriver> | null>(null);
  const [driverLoading, setDriverLoading] = useState(false);

  // Users tab state
  const [userRole, setUserRole] = useState("");
  const [userStatus, setUserStatus] = useState("");
  const [userSearch, setUserSearch] = useState("");
  const [userPage, setUserPage] = useState(0);
  const [userData, setUserData] = useState<PaginatedResult<AdminUser> | null>(null);
  const [userLoading, setUserLoading] = useState(false);

  // Orders tab state
  const [orderStatus, setOrderStatus] = useState("");
  const [orderPage, setOrderPage] = useState(0);
  const [orderData, setOrderData] = useState<PaginatedResult<AdminOrder> | null>(null);
  const [orderLoading, setOrderLoading] = useState(false);
  const [selectedOrder, setSelectedOrder] = useState<AdminOrder | null>(null);

  // Metrics tab state
  const [metricsFrom, setMetricsFrom] = useState("");
  const [metricsTo, setMetricsTo] = useState("");
  const [metricsData, setMetricsData] = useState<AdminMetrics | null>(null);
  const [metricsLoading, setMetricsLoading] = useState(false);

  // Audit Log tab state
  const [auditAction, setAuditAction] = useState("");
  const [auditTargetType, setAuditTargetType] = useState("");
  const [auditPage, setAuditPage] = useState(0);
  const [auditData, setAuditData] = useState<PaginatedResult<AdminAuditLog> | null>(null);
  const [auditLoading, setAuditLoading] = useState(false);

  // Reason dialog + inline action spinner
  const [dialog, setDialog] = useState<ReasonDialogState | null>(null);
  const [dialogReason, setDialogReason] = useState("");
  const [dialogError, setDialogError] = useState<string | null>(null);
  const [actionBusyId, setActionBusyId] = useState<string | null>(null);
  const [dialogSubmitting, setDialogSubmitting] = useState(false);

  useEffect(() => {
    if (!getToken()) {
      router.push("/login");
      return;
    }
    let cancelled = false;
    fetchMe()
      .then((user) => {
        if (!cancelled) {
          setMe(user);
        }
      })
      .catch((err) => {
        if (cancelled) return;
        if (err instanceof ApiError && err.status === 401) return;
        setBannerError(err instanceof Error ? err.message : "Failed to verify session");
      })
      .finally(() => {
        if (!cancelled) {
          setAuthLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [router]);

  const loadRestaurants = useCallback(async () => {
    setRestLoading(true);
    setBannerError(null);
    try {
      const data = await fetchAdminRestaurants({
        status: restStatus || undefined,
        q: restSearch,
        page: restPage,
        size: 15,
      });
      setRestData(data);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setBannerError(err instanceof Error ? err.message : "Failed to load restaurants");
    } finally {
      setRestLoading(false);
    }
  }, [restStatus, restSearch, restPage]);

  const loadDrivers = useCallback(async () => {
    setDriverLoading(true);
    setBannerError(null);
    try {
      const data = await fetchAdminDrivers({
        status: driverStatus || undefined,
        page: driverPage,
        size: 15,
      });
      setDriverData(data);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setBannerError(err instanceof Error ? err.message : "Failed to load drivers");
    } finally {
      setDriverLoading(false);
    }
  }, [driverStatus, driverPage]);

  const loadUsers = useCallback(async () => {
    setUserLoading(true);
    setBannerError(null);
    try {
      const data = await fetchAdminUsers({
        role: userRole || undefined,
        status: userStatus || undefined,
        q: userSearch,
        page: userPage,
        size: 15,
      });
      setUserData(data);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setBannerError(err instanceof Error ? err.message : "Failed to load users");
    } finally {
      setUserLoading(false);
    }
  }, [userRole, userStatus, userSearch, userPage]);

  const loadOrders = useCallback(async () => {
    setOrderLoading(true);
    setBannerError(null);
    try {
      const data = await fetchAdminOrders({
        status: orderStatus || undefined,
        page: orderPage,
        size: 15,
      });
      setOrderData(data);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setBannerError(err instanceof Error ? err.message : "Failed to load orders");
    } finally {
      setOrderLoading(false);
    }
  }, [orderStatus, orderPage]);

  const loadMetrics = useCallback(async () => {
    setMetricsLoading(true);
    setBannerError(null);
    try {
      const data = await fetchAdminMetrics({
        from: metricsFrom ? new Date(metricsFrom).toISOString() : undefined,
        to: metricsTo ? new Date(metricsTo).toISOString() : undefined,
      });
      setMetricsData(data);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setBannerError(err instanceof Error ? err.message : "Failed to load metrics");
    } finally {
      setMetricsLoading(false);
    }
  }, [metricsFrom, metricsTo]);

  const loadAuditLogs = useCallback(async () => {
    setAuditLoading(true);
    setBannerError(null);
    try {
      const data = await fetchAdminAuditLogs({
        action: auditAction || undefined,
        targetType: auditTargetType || undefined,
        page: auditPage,
        size: 20,
      });
      setAuditData(data);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setBannerError(err instanceof Error ? err.message : "Failed to load audit logs");
    } finally {
      setAuditLoading(false);
    }
  }, [auditAction, auditTargetType, auditPage]);

  useEffect(() => {
    if (me?.role !== "ADMIN") return;
    let cancelled = false;
    void Promise.resolve().then(() => {
      if (cancelled) return;
      if (activeTab === "restaurants") void loadRestaurants();
      if (activeTab === "drivers") void loadDrivers();
      if (activeTab === "users") void loadUsers();
      if (activeTab === "orders") void loadOrders();
      if (activeTab === "metrics") void loadMetrics();
      if (activeTab === "audit") void loadAuditLogs();
    });
    return () => {
      cancelled = true;
    };
  }, [
    me?.role,
    activeTab,
    loadRestaurants,
    loadDrivers,
    loadUsers,
    loadOrders,
    loadMetrics,
    loadAuditLogs,
  ]);

  const selectTab = (tabId: AdminTab, focusIndex?: number) => {
    setBannerError(null);
    setBannerNotice(null);
    setActiveTab(tabId);
    if (typeof focusIndex === "number") {
      tabRefs.current[focusIndex]?.focus();
    }
  };

  const handleTabKeyDown = (e: React.KeyboardEvent, index: number) => {
    let nextIndex: number | null = null;
    if (e.key === "ArrowRight") {
      nextIndex = (index + 1) % TABS.length;
    } else if (e.key === "ArrowLeft") {
      nextIndex = (index - 1 + TABS.length) % TABS.length;
    } else if (e.key === "Home") {
      nextIndex = 0;
    } else if (e.key === "End") {
      nextIndex = TABS.length - 1;
    }
    if (nextIndex !== null) {
      e.preventDefault();
      selectTab(TABS[nextIndex].id, nextIndex);
    }
  };

  const openReasonDialog = (config: ReasonDialogState) => {
    setDialogReason("");
    setDialogError(null);
    setDialog(config);
  };

  const handleDialogSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!dialog) return;
    const trimmed = dialogReason.trim();
    if (dialog.requireReason && !trimmed) {
      setDialogError("A reason is required.");
      return;
    }
    if (trimmed.length > MAX_REASON_LENGTH) {
      setDialogError("Reason must be 300 characters or fewer.");
      return;
    }
    setDialogSubmitting(true);
    setDialogError(null);
    setBannerError(null);
    try {
      await dialog.onConfirm(trimmed);
      setDialog(null);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      const message = err instanceof Error ? err.message : "Action failed";
      setDialogError(message);
      setBannerError(message);
    } finally {
      setDialogSubmitting(false);
    }
  };

  const runDirectAction = async (id: string, work: () => Promise<void>) => {
    setActionBusyId(id);
    setBannerError(null);
    setBannerNotice(null);
    try {
      await work();
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setBannerError(err instanceof Error ? err.message : "Action failed");
    } finally {
      setActionBusyId(null);
    }
  };

  if (authLoading) {
    return (
      <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">
        <Skeleton className="h-28 w-full rounded-[var(--radius-xl)]" />
        <Skeleton className="h-96 w-full rounded-[var(--radius-xl)]" />
      </main>
    );
  }

  if (me?.role !== "ADMIN") {
    return (
      <main className="mx-auto max-w-lg px-4 py-12">
        <EmptyState
          icon={<Shield className="h-6 w-6 text-[var(--danger-soft-text)]" aria-hidden="true" />}
          title="Admin Access Required"
          description={`Your account (${me?.role || "unknown"}) does not have permission to access the Admin Console.`}
          action={
            <Link href="/" className={buttonVariants({ variant: "primary" })}>
              Return Home
            </Link>
          }
        />
      </main>
    );
  }

  const restShortSearch = restSearch.trim().length === 1;
  const userShortSearch = userSearch.trim().length === 1;

  return (
    <main className="mx-auto max-w-6xl space-y-6 px-4 py-6 sm:px-6 sm:py-8">
      <Card>
        <CardContent className="space-y-4">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex items-center gap-3">
              <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-[var(--radius-lg)] bg-[var(--accent-soft)] text-[var(--accent-soft-text)]">
                <Shield className="h-5 w-5" aria-hidden="true" />
              </div>
              <div>
                <h1 className="text-2xl font-bold text-[var(--foreground)]">Admin Console</h1>
                <p className="text-sm text-[var(--muted)]">
                  Signed in as {me.email} — review onboarding, monitor orders, and audit actions.
                </p>
              </div>
            </div>
          </div>

          <div
            role="tablist"
            aria-label="Admin sections"
            className="flex flex-wrap gap-2 border-t border-[var(--border-subtle)] pt-4"
          >
            {TABS.map((t, index) => {
              const selected = activeTab === t.id;
              return (
                <button
                  key={t.id}
                  ref={(el) => {
                    tabRefs.current[index] = el;
                  }}
                  id={`admin-tab-${t.id}`}
                  role="tab"
                  type="button"
                  aria-selected={selected}
                  aria-controls={`admin-panel-${t.id}`}
                  tabIndex={selected ? 0 : -1}
                  onClick={() => selectTab(t.id)}
                  onKeyDown={(e) => handleTabKeyDown(e, index)}
                  className={`inline-flex min-h-[44px] items-center gap-2 rounded-[var(--radius-md)] border px-3.5 text-sm font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--focus-ring)] ${
                    selected
                      ? "border-transparent bg-[var(--accent)] text-[var(--accent-foreground)]"
                      : "border-[var(--border)] bg-[var(--surface)] text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
                  }`}
                >
                  {t.icon}
                  {t.label}
                </button>
              );
            })}
          </div>
        </CardContent>
      </Card>

      {bannerError && (
        <div
          role="alert"
          className="flex items-center gap-2 rounded-[var(--radius-lg)] bg-[var(--danger-soft)] px-4 py-3 text-sm font-medium text-[var(--danger-soft-text)]"
        >
          <AlertCircle className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{bannerError}</span>
        </div>
      )}

      {bannerNotice && (
        <div
          role="status"
          className="flex items-center gap-2 rounded-[var(--radius-lg)] bg-[var(--success-soft)] px-4 py-3 text-sm font-medium text-[var(--success-soft-text)]"
        >
          <CheckCircle2 className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{bannerNotice}</span>
        </div>
      )}

      {activeTab === "restaurants" && (
        <section
          id="admin-panel-restaurants"
          role="tabpanel"
          aria-labelledby="admin-tab-restaurants"
        >
          <Card>
            <CardContent className="space-y-4">
              <div className="flex flex-wrap items-end justify-between gap-3">
                <div className="grid flex-1 gap-3 sm:grid-cols-2 lg:max-w-xl">
                  <Select
                    id="admin-rest-status"
                    label="Restaurant Status"
                    value={restStatus}
                    onChange={(e) => {
                      setRestPage(0);
                      setRestStatus(e.target.value);
                    }}
                  >
                    <option value="">All statuses</option>
                    <option value="PENDING_APPROVAL">PENDING_APPROVAL</option>
                    <option value="ACTIVE">ACTIVE</option>
                    <option value="REJECTED">REJECTED</option>
                    <option value="SUSPENDED">SUSPENDED</option>
                  </Select>
                  <Input
                    id="admin-rest-search"
                    label="Search Restaurants"
                    type="search"
                    value={restSearch}
                    onChange={(e) => {
                      setRestPage(0);
                      setRestSearch(e.target.value);
                    }}
                    placeholder="Name or cuisine (min 2 chars)"
                    error={
                      restShortSearch
                        ? "Enter at least 2 characters to search."
                        : undefined
                    }
                  />
                </div>
                <Button variant="outline" size="sm" onClick={() => void loadRestaurants()}>
                  <RefreshCw className="h-4 w-4" aria-hidden="true" />
                  Refresh
                </Button>
              </div>

              {restLoading ? (
                <div className="space-y-3">
                  <Skeleton className="h-16 w-full" />
                  <Skeleton className="h-16 w-full" />
                </div>
              ) : !restData || restData.content.length === 0 ? (
                <EmptyState
                  title="No restaurants match"
                  description="Adjust the status filter or search query."
                />
              ) : (
                <>
                  <div className="hidden overflow-x-auto md:block">
                    <table className="w-full border-collapse text-left text-sm">
                      <thead>
                        <tr className="border-b border-[var(--border-subtle)] text-xs font-semibold text-[var(--muted)] uppercase">
                          <th className="py-2.5 pr-4">Restaurant</th>
                          <th className="py-2.5 pr-4">Status</th>
                          <th className="py-2.5 pr-4">Address</th>
                          <th className="py-2.5 text-right">Actions</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[var(--border-subtle)]">
                        {restData.content.map((r) => (
                          <tr key={r.id}>
                            <td className="py-3 pr-4">
                              <p className="font-semibold text-[var(--foreground)]">{r.name}</p>
                              <p className="text-xs text-[var(--muted)]">
                                {r.cuisine || "Cuisine unset"}
                              </p>
                              {(r.rejectionReason || r.suspensionReason) && (
                                <p className="mt-0.5 text-xs text-[var(--danger-soft-text)]">
                                  Reason: {r.rejectionReason || r.suspensionReason}
                                </p>
                              )}
                            </td>
                            <td className="py-3 pr-4">
                              <div className="flex flex-wrap gap-1">
                                <Badge variant={statusBadgeVariant(r.status)}>{r.status}</Badge>
                                {r.paused && <Badge variant="warning">PAUSED</Badge>}
                              </div>
                            </td>
                            <td className="py-3 pr-4 text-xs text-[var(--muted)]">
                              {r.addressLine}
                            </td>
                            <td className="py-3 text-right">
                              <div className="inline-flex flex-wrap justify-end gap-2">
                                {renderRestaurantActions(r)}
                              </div>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  <div className="space-y-3 md:hidden" data-testid="admin-restaurants-cards">
                    {restData.content.map((r) => (
                      <div
                        key={r.id}
                        className="space-y-3 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] p-4"
                      >
                        <div className="flex flex-wrap items-center gap-2">
                          <h2 className="font-semibold text-[var(--foreground)]">{r.name}</h2>
                          <Badge variant={statusBadgeVariant(r.status)}>{r.status}</Badge>
                          {r.paused && <Badge variant="warning">PAUSED</Badge>}
                        </div>
                        <p className="text-xs text-[var(--muted)]">
                          {r.cuisine || "Cuisine unset"} · {r.addressLine}
                        </p>
                        {(r.rejectionReason || r.suspensionReason) && (
                          <p className="text-xs text-[var(--danger-soft-text)]">
                            Reason: {r.rejectionReason || r.suspensionReason}
                          </p>
                        )}
                        <div className="flex flex-wrap gap-2">{renderRestaurantActions(r)}</div>
                      </div>
                    ))}
                  </div>

                  <PaginationBar
                    page={restData.page}
                    totalPages={restData.totalPages}
                    first={restData.first}
                    last={restData.last}
                    onPageChange={setRestPage}
                  />
                </>
              )}
            </CardContent>
          </Card>
        </section>
      )}

      {activeTab === "drivers" && (
        <section id="admin-panel-drivers" role="tabpanel" aria-labelledby="admin-tab-drivers">
          <Card>
            <CardContent className="space-y-4">
              <div className="flex flex-wrap items-end justify-between gap-3">
                <div className="w-full max-w-xs">
                  <Select
                    id="admin-driver-status"
                    label="Driver Status"
                    value={driverStatus}
                    onChange={(e) => {
                      setDriverPage(0);
                      setDriverStatus(e.target.value);
                    }}
                  >
                    <option value="">All statuses</option>
                    <option value="PENDING_APPROVAL">PENDING_APPROVAL</option>
                    <option value="OFFLINE">OFFLINE</option>
                    <option value="ONLINE">ONLINE</option>
                    <option value="BUSY">BUSY</option>
                    <option value="SUSPENDED">SUSPENDED</option>
                  </Select>
                </div>
                <Button variant="outline" size="sm" onClick={() => void loadDrivers()}>
                  <RefreshCw className="h-4 w-4" aria-hidden="true" />
                  Refresh
                </Button>
              </div>

              {driverLoading ? (
                <div className="space-y-3">
                  <Skeleton className="h-16 w-full" />
                  <Skeleton className="h-16 w-full" />
                </div>
              ) : !driverData || driverData.content.length === 0 ? (
                <EmptyState title="No drivers found" description="No drivers match this filter." />
              ) : (
                <>
                  <div className="hidden overflow-x-auto md:block">
                    <table className="w-full border-collapse text-left text-sm">
                      <thead>
                        <tr className="border-b border-[var(--border-subtle)] text-xs font-semibold text-[var(--muted)] uppercase">
                          <th className="py-2.5 pr-4">Driver</th>
                          <th className="py-2.5 pr-4">Status</th>
                          <th className="py-2.5 pr-4">Vehicle / Location</th>
                          <th className="py-2.5 text-right">Actions</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[var(--border-subtle)]">
                        {driverData.content.map((d) => (
                          <tr key={d.id}>
                            <td className="py-3 pr-4">
                              <p className="font-semibold text-[var(--foreground)]">{d.fullName}</p>
                              {d.suspensionReason && (
                                <p className="text-xs text-[var(--danger-soft-text)]">
                                  Reason: {d.suspensionReason}
                                </p>
                              )}
                            </td>
                            <td className="py-3 pr-4">
                              <Badge variant={statusBadgeVariant(d.status)}>{d.status}</Badge>
                            </td>
                            <td className="py-3 pr-4 text-xs text-[var(--muted)]">
                              {d.vehicleType} · {d.licenseNumber} ·{" "}
                              {d.hasLocation ? "Location pinged" : "No location yet"}
                            </td>
                            <td className="py-3 text-right">
                              <div className="inline-flex flex-wrap justify-end gap-2">
                                {renderDriverActions(d)}
                              </div>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  <div className="space-y-3 md:hidden" data-testid="admin-drivers-cards">
                    {driverData.content.map((d) => (
                      <div
                        key={d.id}
                        className="space-y-3 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] p-4"
                      >
                        <div className="flex flex-wrap items-center gap-2">
                          <h2 className="font-semibold text-[var(--foreground)]">{d.fullName}</h2>
                          <Badge variant={statusBadgeVariant(d.status)}>{d.status}</Badge>
                        </div>
                        <p className="text-xs text-[var(--muted)]">
                          Vehicle: {d.vehicleType} · License: {d.licenseNumber} ·{" "}
                          {d.hasLocation ? "Location pinged" : "No location yet"}
                        </p>
                        {d.suspensionReason && (
                          <p className="text-xs text-[var(--danger-soft-text)]">
                            Reason: {d.suspensionReason}
                          </p>
                        )}
                        <div className="flex flex-wrap gap-2">{renderDriverActions(d)}</div>
                      </div>
                    ))}
                  </div>

                  <PaginationBar
                    page={driverData.page}
                    totalPages={driverData.totalPages}
                    first={driverData.first}
                    last={driverData.last}
                    onPageChange={setDriverPage}
                  />
                </>
              )}
            </CardContent>
          </Card>
        </section>
      )}

      {activeTab === "users" && (
        <section id="admin-panel-users" role="tabpanel" aria-labelledby="admin-tab-users">
          <Card>
            <CardContent className="space-y-4">
              <div className="flex flex-wrap items-end justify-between gap-3">
                <div className="grid flex-1 gap-3 sm:grid-cols-3">
                  <Select
                    id="admin-user-role"
                    label="User Role"
                    value={userRole}
                    onChange={(e) => {
                      setUserPage(0);
                      setUserRole(e.target.value);
                    }}
                  >
                    <option value="">All roles</option>
                    <option value="CUSTOMER">CUSTOMER</option>
                    <option value="RESTAURANT_OWNER">RESTAURANT_OWNER</option>
                    <option value="DRIVER">DRIVER</option>
                    <option value="ADMIN">ADMIN</option>
                  </Select>
                  <Select
                    id="admin-user-status"
                    label="User Status"
                    value={userStatus}
                    onChange={(e) => {
                      setUserPage(0);
                      setUserStatus(e.target.value);
                    }}
                  >
                    <option value="">All statuses</option>
                    <option value="ACTIVE">ACTIVE</option>
                    <option value="SUSPENDED">SUSPENDED</option>
                  </Select>
                  <Input
                    id="admin-user-search"
                    label="Search Users"
                    type="search"
                    value={userSearch}
                    onChange={(e) => {
                      setUserPage(0);
                      setUserSearch(e.target.value);
                    }}
                    placeholder="Email or name (min 2 chars)"
                    error={
                      userShortSearch
                        ? "Enter at least 2 characters to search."
                        : undefined
                    }
                  />
                </div>
                <Button variant="outline" size="sm" onClick={() => void loadUsers()}>
                  <RefreshCw className="h-4 w-4" aria-hidden="true" />
                  Refresh
                </Button>
              </div>

              {userLoading ? (
                <div className="space-y-3">
                  <Skeleton className="h-16 w-full" />
                  <Skeleton className="h-16 w-full" />
                </div>
              ) : !userData || userData.content.length === 0 ? (
                <EmptyState title="No users match" description="No users matched your filter." />
              ) : (
                <>
                  <div className="hidden overflow-x-auto md:block">
                    <table className="w-full border-collapse text-left text-sm">
                      <thead>
                        <tr className="border-b border-[var(--border-subtle)] text-xs font-semibold text-[var(--muted)] uppercase">
                          <th className="py-2.5 pr-4">User</th>
                          <th className="py-2.5 pr-4">Role</th>
                          <th className="py-2.5 pr-4">Status</th>
                          <th className="py-2.5 pr-4">Joined</th>
                          <th className="py-2.5 text-right">Actions</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[var(--border-subtle)]">
                        {userData.content.map((u) => (
                          <tr key={u.id}>
                            <td className="py-3 pr-4">
                              <p className="font-semibold text-[var(--foreground)]">{u.fullName}</p>
                              <p className="text-xs text-[var(--muted)]">{u.email}</p>
                            </td>
                            <td className="py-3 pr-4">
                              <Badge variant="info">{u.role}</Badge>
                            </td>
                            <td className="py-3 pr-4">
                              <Badge variant={statusBadgeVariant(u.status)}>{u.status}</Badge>
                            </td>
                            <td className="py-3 pr-4 text-xs text-[var(--muted)]">
                              {formatLocalDateTime(u.createdAt, mounted)}
                            </td>
                            <td className="py-3 text-right">{renderUserActions(u)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  <div className="space-y-3 md:hidden" data-testid="admin-users-cards">
                    {userData.content.map((u) => (
                      <div
                        key={u.id}
                        className="space-y-3 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] p-4"
                      >
                        <div className="flex flex-wrap items-center gap-2">
                          <h2 className="font-semibold text-[var(--foreground)]">{u.fullName}</h2>
                          <Badge variant="info">{u.role}</Badge>
                          <Badge variant={statusBadgeVariant(u.status)}>{u.status}</Badge>
                        </div>
                        <p className="text-xs text-[var(--muted)]">
                          {u.email} · Joined {formatLocalDateTime(u.createdAt, mounted)}
                        </p>
                        <div>{renderUserActions(u)}</div>
                      </div>
                    ))}
                  </div>

                  <PaginationBar
                    page={userData.page}
                    totalPages={userData.totalPages}
                    first={userData.first}
                    last={userData.last}
                    onPageChange={setUserPage}
                  />
                </>
              )}
            </CardContent>
          </Card>
        </section>
      )}

      {activeTab === "orders" && (
        <section id="admin-panel-orders" role="tabpanel" aria-labelledby="admin-tab-orders">
          <Card>
            <CardContent className="space-y-4">
              <div className="flex flex-wrap items-end justify-between gap-3">
                <div className="w-full max-w-xs">
                  <Select
                    id="admin-order-status"
                    label="Order Status"
                    value={orderStatus}
                    onChange={(e) => {
                      setOrderPage(0);
                      setOrderStatus(e.target.value);
                    }}
                  >
                    <option value="">All order statuses</option>
                    <option value="PENDING_PAYMENT">PENDING_PAYMENT</option>
                    <option value="PAID">PAID</option>
                    <option value="ACCEPTED">ACCEPTED</option>
                    <option value="PREPARING">PREPARING</option>
                    <option value="READY">READY</option>
                    <option value="OUT_FOR_DELIVERY">OUT_FOR_DELIVERY</option>
                    <option value="DELIVERED">DELIVERED</option>
                    <option value="CANCELLED">CANCELLED</option>
                  </Select>
                </div>
                <Button variant="outline" size="sm" onClick={() => void loadOrders()}>
                  <RefreshCw className="h-4 w-4" aria-hidden="true" />
                  Refresh
                </Button>
              </div>

              {orderLoading ? (
                <div className="space-y-3">
                  <Skeleton className="h-16 w-full" />
                  <Skeleton className="h-16 w-full" />
                </div>
              ) : !orderData || orderData.content.length === 0 ? (
                <EmptyState title="No orders found" description="No orders match this filter." />
              ) : (
                <>
                  <div className="hidden overflow-x-auto md:block">
                    <table className="w-full border-collapse text-left text-sm">
                      <thead>
                        <tr className="border-b border-[var(--border-subtle)] text-xs font-semibold text-[var(--muted)] uppercase">
                          <th className="py-2.5 pr-4">Order</th>
                          <th className="py-2.5 pr-4">Status</th>
                          <th className="py-2.5 pr-4">Customer / Driver</th>
                          <th className="py-2.5 pr-4">Total</th>
                          <th className="py-2.5 text-right">Actions</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[var(--border-subtle)]">
                        {orderData.content.map((o) => (
                          <tr key={o.id}>
                            <td className="py-3 pr-4">
                              <p className="font-semibold text-[var(--foreground)]">
                                {o.restaurantName}
                              </p>
                              <p className="font-mono text-xs text-[var(--muted)]">
                                #{o.id.slice(0, 8)}
                              </p>
                            </td>
                            <td className="py-3 pr-4">
                              <div className="flex flex-wrap gap-1">
                                <Badge variant={statusBadgeVariant(o.status)}>{o.status}</Badge>
                                {o.deliveryStatus && (
                                  <Badge variant="neutral">Delivery: {o.deliveryStatus}</Badge>
                                )}
                              </div>
                            </td>
                            <td className="py-3 pr-4 text-xs text-[var(--muted)]">
                              Customer: {o.customerFirstName}
                              {o.driverFirstName ? ` · Driver: ${o.driverFirstName}` : ""}
                            </td>
                            <td className="py-3 pr-4 font-semibold text-[var(--foreground)]">
                              {formatINR(o.totalAmountInCents)}
                            </td>
                            <td className="py-3 text-right">
                              <div className="inline-flex flex-wrap justify-end gap-2">
                                {renderOrderActions(o)}
                              </div>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  <div className="space-y-3 md:hidden" data-testid="admin-orders-cards">
                    {orderData.content.map((o) => (
                      <div
                        key={o.id}
                        className="space-y-3 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] p-4"
                      >
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-mono text-xs text-[var(--muted)]">
                            #{o.id.slice(0, 8)}
                          </span>
                          <h2 className="font-semibold text-[var(--foreground)]">
                            {o.restaurantName}
                          </h2>
                          <Badge variant={statusBadgeVariant(o.status)}>{o.status}</Badge>
                          {o.deliveryStatus && (
                            <Badge variant="neutral">Delivery: {o.deliveryStatus}</Badge>
                          )}
                        </div>
                        <p className="text-xs text-[var(--muted)]">
                          Customer: {o.customerFirstName} · Total: {formatINR(o.totalAmountInCents)}
                          {o.driverFirstName ? ` · Driver: ${o.driverFirstName}` : ""}
                        </p>
                        <div className="flex flex-wrap gap-2">{renderOrderActions(o)}</div>
                      </div>
                    ))}
                  </div>

                  <PaginationBar
                    page={orderData.page}
                    totalPages={orderData.totalPages}
                    first={orderData.first}
                    last={orderData.last}
                    onPageChange={setOrderPage}
                  />
                </>
              )}
            </CardContent>
          </Card>
        </section>
      )}

      {activeTab === "metrics" && (
        <section id="admin-panel-metrics" role="tabpanel" aria-labelledby="admin-tab-metrics">
          <Card>
            <CardContent className="space-y-6">
              <div className="flex flex-wrap items-end justify-between gap-3">
                <div className="flex flex-wrap items-end gap-3">
                  <Input
                    id="admin-metrics-from"
                    label="From"
                    type="date"
                    value={metricsFrom}
                    onChange={(e) => setMetricsFrom(e.target.value)}
                  />
                  <Input
                    id="admin-metrics-to"
                    label="To"
                    type="date"
                    value={metricsTo}
                    onChange={(e) => setMetricsTo(e.target.value)}
                  />
                </div>
                <Button variant="outline" size="sm" onClick={() => void loadMetrics()}>
                  <RefreshCw className="h-4 w-4" aria-hidden="true" />
                  Refresh
                </Button>
              </div>

              {metricsLoading ? (
                <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
                  <Skeleton className="h-28 w-full" />
                  <Skeleton className="h-28 w-full" />
                  <Skeleton className="h-28 w-full" />
                </div>
              ) : !metricsData ? (
                <EmptyState title="No metrics loaded" description="Try refreshing the window." />
              ) : (
                <div className="space-y-6">
                  <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
                    <MetricCard
                      label="Paid GMV"
                      value={formatINR(metricsData.gmvInCents)}
                      helpText="Orders created in window where paid_at IS NOT NULL and status <> 'CANCELLED'."
                    />
                    <MetricCard
                      label="Refunded Total"
                      value={formatINR(metricsData.refundedTotalInCents)}
                      helpText="Refunds created in window with status = 'PROCESSED' (PENDING/FAILED excluded)."
                    />
                    <MetricCard
                      label="Active Restaurants"
                      value={String(metricsData.activeRestaurants)}
                      helpText="Current non-deleted ACTIVE restaurants."
                    />
                    <MetricCard
                      label="Online Drivers"
                      value={String(metricsData.onlineDrivers)}
                      helpText="Drivers currently ONLINE."
                    />
                    <MetricCard
                      label="Busy Drivers"
                      value={String(metricsData.busyDrivers)}
                      helpText="Drivers currently BUSY on delivery."
                    />
                  </div>

                  <div className="grid gap-4 md:grid-cols-2">
                    <BarBreakdownCard
                      title="Orders by Status"
                      entries={Object.entries(metricsData.ordersByStatus)}
                      emptyMessage="No orders in selected window."
                    />
                    <BarBreakdownCard
                      title="Users by Role"
                      entries={Object.entries(metricsData.usersByRole)}
                      emptyMessage="No users recorded."
                    />
                  </div>
                </div>
              )}
            </CardContent>
          </Card>
        </section>
      )}

      {activeTab === "audit" && (
        <section id="admin-panel-audit" role="tabpanel" aria-labelledby="admin-tab-audit">
          <Card>
            <CardContent className="space-y-4">
              <div className="flex flex-wrap items-end justify-between gap-3">
                <div className="grid flex-1 gap-3 sm:grid-cols-2 lg:max-w-xl">
                  <Input
                    id="admin-audit-action"
                    label="Action Filter"
                    value={auditAction}
                    onChange={(e) => {
                      setAuditPage(0);
                      setAuditAction(e.target.value);
                    }}
                    placeholder="e.g., ORDER_FORCE_CANCEL"
                  />
                  <Input
                    id="admin-audit-target"
                    label="Target Type"
                    value={auditTargetType}
                    onChange={(e) => {
                      setAuditPage(0);
                      setAuditTargetType(e.target.value);
                    }}
                    placeholder="ORDER, USER, RESTAURANT, DRIVER"
                  />
                </div>
                <Button variant="outline" size="sm" onClick={() => void loadAuditLogs()}>
                  <RefreshCw className="h-4 w-4" aria-hidden="true" />
                  Refresh
                </Button>
              </div>

              {auditLoading ? (
                <div className="space-y-3">
                  <Skeleton className="h-14 w-full" />
                  <Skeleton className="h-14 w-full" />
                </div>
              ) : !auditData || auditData.content.length === 0 ? (
                <EmptyState
                  title="No audit log entries"
                  description="No admin mutations match these filters."
                />
              ) : (
                <>
                  <div className="hidden overflow-x-auto md:block">
                    <table className="w-full border-collapse text-left text-sm">
                      <thead>
                        <tr className="border-b border-[var(--border-subtle)] text-xs font-semibold text-[var(--muted)] uppercase">
                          <th className="py-2.5 pr-4">Action</th>
                          <th className="py-2.5 pr-4">Target</th>
                          <th className="py-2.5 pr-4">Reason</th>
                          <th className="py-2.5">Time</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[var(--border-subtle)]">
                        {auditData.content.map((entry) => (
                          <tr key={entry.id}>
                            <td className="py-2.5 pr-4 font-semibold text-[var(--foreground)]">
                              {entry.action}
                            </td>
                            <td className="py-2.5 pr-4 font-mono text-xs text-[var(--muted)]">
                              {entry.targetType} ({entry.targetId.slice(0, 8)}…)
                            </td>
                            <td className="py-2.5 pr-4 text-xs text-[var(--foreground)]">
                              {entry.reason || "—"}
                            </td>
                            <td className="py-2.5 text-xs text-[var(--muted)]">
                              {formatLocalDateTime(entry.createdAt, mounted)}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  <div className="space-y-2 md:hidden" data-testid="admin-audit-cards">
                    {auditData.content.map((entry) => (
                      <div
                        key={entry.id}
                        className="rounded-[var(--radius-lg)] border border-[var(--border-subtle)] p-3 text-xs"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <span className="font-semibold text-[var(--foreground)]">
                            {entry.action} · {entry.targetType} ({entry.targetId.slice(0, 8)}…)
                          </span>
                          <span className="text-[var(--muted)]">
                            {formatLocalDateTime(entry.createdAt, mounted)}
                          </span>
                        </div>
                        <p className="mt-1 text-[var(--muted)]">
                          Actor: {entry.actorUserId}
                          {entry.reason ? ` · Reason: ${entry.reason}` : ""}
                        </p>
                      </div>
                    ))}
                  </div>

                  <PaginationBar
                    page={auditData.page}
                    totalPages={auditData.totalPages}
                    first={auditData.first}
                    last={auditData.last}
                    onPageChange={setAuditPage}
                  />
                </>
              )}
            </CardContent>
          </Card>
        </section>
      )}

      <Dialog
        open={Boolean(selectedOrder)}
        onClose={() => setSelectedOrder(null)}
        title={selectedOrder ? `Order ${selectedOrder.id.slice(0, 8)}…` : "Order Details"}
        description={selectedOrder?.restaurantName}
        className="max-w-lg"
      >
        {selectedOrder && (
          <div className="max-h-[70vh] space-y-4 overflow-y-auto pr-1 text-sm">
            <dl className="space-y-1.5">
              <div>
                <dt className="inline font-medium text-[var(--muted)]">Customer: </dt>
                <dd className="inline text-[var(--foreground)]">
                  {selectedOrder.customerFirstName}
                </dd>
              </div>
              <div>
                <dt className="inline font-medium text-[var(--muted)]">Address: </dt>
                <dd className="inline text-[var(--foreground)]">
                  {selectedOrder.deliveryAddress}
                </dd>
              </div>
              <div>
                <dt className="inline font-medium text-[var(--muted)]">Status: </dt>
                <dd className="inline font-semibold text-[var(--foreground)]">
                  {selectedOrder.status}
                </dd>
              </div>
              <div>
                <dt className="inline font-medium text-[var(--muted)]">Driver: </dt>
                <dd className="inline text-[var(--foreground)]">
                  {selectedOrder.driverFirstName || "Unassigned"} (
                  {selectedOrder.deliveryStatus || "NONE"})
                </dd>
              </div>
              <div>
                <dt className="inline font-medium text-[var(--muted)]">Total: </dt>
                <dd className="inline font-semibold text-[var(--foreground)]">
                  {formatINR(selectedOrder.totalAmountInCents)}
                </dd>
              </div>
              {selectedOrder.rejectionReason && (
                <div className="text-[var(--danger-soft-text)]">
                  <dt className="inline font-medium">Reason: </dt>
                  <dd className="inline">{selectedOrder.rejectionReason}</dd>
                </div>
              )}
              <div className="pt-1 text-xs text-[var(--muted)]">
                Created: {formatLocalDateTime(selectedOrder.createdAt, mounted)} · Paid:{" "}
                {formatLocalDateTime(selectedOrder.paidAt, mounted)} · Ready:{" "}
                {formatLocalDateTime(selectedOrder.readyAt, mounted)}
              </div>
            </dl>
            <div>
              <h3 className="text-sm font-semibold text-[var(--foreground)]">Items</h3>
              <ul className="mt-2 divide-y divide-[var(--border-subtle)] rounded-[var(--radius-lg)] border border-[var(--border-subtle)] text-sm">
                {selectedOrder.items.map((item, idx) => (
                  <li key={`${item.name}-${idx}`} className="flex justify-between px-3 py-2">
                    <span>
                      {item.quantity} × {item.name}
                    </span>
                    <span className="font-medium">
                      {formatINR(item.priceInCents * item.quantity)}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          </div>
        )}
      </Dialog>

      <Dialog
        open={Boolean(dialog)}
        onClose={() => {
          if (!dialogSubmitting) setDialog(null);
        }}
        title={dialog?.title ?? "Confirm Action"}
        description={dialog?.description}
      >
        {dialog && (
          <form onSubmit={(e) => void handleDialogSubmit(e)} className="space-y-4">
            <Textarea
              id="admin-reason-input"
              label={`Reason ${dialog.requireReason ? "(required)" : "(optional)"}`}
              rows={3}
              maxLength={MAX_REASON_LENGTH}
              value={dialogReason}
              onChange={(e) => {
                setDialogReason(e.target.value);
                if (dialogError) setDialogError(null);
              }}
              placeholder="Enter reason (max 300 characters)"
              error={dialogError ?? undefined}
              helperText={`${dialogReason.length}/${MAX_REASON_LENGTH} characters`}
            />
            <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
              <Button
                type="button"
                variant="outline"
                disabled={dialogSubmitting}
                onClick={() => setDialog(null)}
              >
                Cancel
              </Button>
              <Button type="submit" variant="danger" isLoading={dialogSubmitting}>
                {dialog.confirmLabel}
              </Button>
            </div>
          </form>
        )}
      </Dialog>
    </main>
  );

  function renderRestaurantActions(r: AdminRestaurant) {
    return (
      <>
        {r.status === "PENDING_APPROVAL" && (
          <>
            <Button
              size="sm"
              variant="primary"
              isLoading={actionBusyId === r.id}
              onClick={() =>
                void runDirectAction(r.id, async () => {
                  await approveAdminRestaurant(r.id);
                  const msg = `Approved restaurant "${r.name}".`;
                  setBannerNotice(msg);
                  showToast({ variant: "success", title: msg });
                  await loadRestaurants();
                })
              }
            >
              Approve
            </Button>
            <Button
              size="sm"
              variant="outline"
              onClick={() =>
                openReasonDialog({
                  title: `Reject ${r.name}`,
                  description: "Provide a rejection reason shown to the applicant.",
                  confirmLabel: "Reject Restaurant",
                  requireReason: true,
                  onConfirm: async (reason) => {
                    await rejectAdminRestaurant(r.id, reason);
                    setBannerNotice(`Rejected restaurant "${r.name}".`);
                    await loadRestaurants();
                  },
                })
              }
              className="border-[var(--danger)] text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
            >
              Reject
            </Button>
          </>
        )}
        {r.status === "ACTIVE" && (
          <Button
            size="sm"
            variant="outline"
            onClick={() =>
              openReasonDialog({
                title: `Suspend ${r.name}`,
                description:
                  "Suspended restaurants are hidden from search and cannot take orders.",
                confirmLabel: "Suspend Restaurant",
                requireReason: true,
                onConfirm: async (reason) => {
                  await suspendAdminRestaurant(r.id, reason);
                  setBannerNotice(`Suspended restaurant "${r.name}".`);
                  await loadRestaurants();
                },
              })
            }
            className="border-[var(--danger)] text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
          >
            Suspend
          </Button>
        )}
        {r.status === "SUSPENDED" && (
          <Button
            size="sm"
            variant="outline"
            isLoading={actionBusyId === r.id}
            onClick={() =>
              void runDirectAction(r.id, async () => {
                await reinstateAdminRestaurant(r.id);
                setBannerNotice(`Reinstated restaurant "${r.name}".`);
                await loadRestaurants();
              })
            }
          >
            Reinstate
          </Button>
        )}
      </>
    );
  }

  function renderDriverActions(d: AdminDriver) {
    return (
      <>
        {d.status === "PENDING_APPROVAL" && (
          <Button
            size="sm"
            variant="primary"
            isLoading={actionBusyId === d.id}
            onClick={() =>
              void runDirectAction(d.id, async () => {
                await approveAdminDriver(d.id);
                setBannerNotice(`Approved driver ${d.fullName}.`);
                await loadDrivers();
              })
            }
          >
            Approve
          </Button>
        )}
        {d.status !== "PENDING_APPROVAL" && d.status !== "SUSPENDED" && (
          <Button
            size="sm"
            variant="outline"
            onClick={() =>
              openReasonDialog({
                title: `Suspend ${d.fullName}`,
                description:
                  d.status === "BUSY"
                    ? "Driver currently has an active delivery; suspending does not auto-cancel or unassign the order."
                    : "Provide a reason for suspending this driver.",
                confirmLabel: "Suspend Driver",
                requireReason: true,
                onConfirm: async (reason) => {
                  const updated = await suspendAdminDriver(d.id, reason);
                  setBannerNotice(updated.warning || `Suspended driver ${d.fullName}.`);
                  await loadDrivers();
                },
              })
            }
            className="border-[var(--danger)] text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
          >
            Suspend
          </Button>
        )}
        {d.status === "SUSPENDED" && (
          <Button
            size="sm"
            variant="outline"
            isLoading={actionBusyId === d.id}
            onClick={() =>
              void runDirectAction(d.id, async () => {
                await reinstateAdminDriver(d.id);
                setBannerNotice(`Reinstated driver ${d.fullName}.`);
                await loadDrivers();
              })
            }
          >
            Reinstate
          </Button>
        )}
      </>
    );
  }

  function renderUserActions(u: AdminUser) {
    return (
      <div className="inline-flex flex-wrap justify-end gap-2">
        {u.status === "ACTIVE" && (
          <Button
            size="sm"
            variant="outline"
            onClick={() =>
              openReasonDialog({
                title: `Suspend ${u.email}`,
                description:
                  u.role === "ADMIN"
                    ? "Admin accounts are protected against self or last-admin suspension."
                    : "Suspending blocks login and invalidates active JWT requests.",
                confirmLabel: "Suspend User",
                requireReason: false,
                onConfirm: async (reason) => {
                  await suspendAdminUser(u.id, reason || undefined);
                  setBannerNotice(`Suspended user ${u.email}.`);
                  await loadUsers();
                },
              })
            }
            className="border-[var(--danger)] text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
          >
            Suspend
          </Button>
        )}
        {u.status === "SUSPENDED" && (
          <Button
            size="sm"
            variant="outline"
            isLoading={actionBusyId === u.id}
            onClick={() =>
              void runDirectAction(u.id, async () => {
                await activateAdminUser(u.id);
                setBannerNotice(`Activated user ${u.email}.`);
                await loadUsers();
              })
            }
          >
            Activate
          </Button>
        )}
      </div>
    );
  }

  function renderOrderActions(o: AdminOrder) {
    return (
      <>
        <Button
          size="sm"
          variant="outline"
          onClick={() =>
            void runDirectAction(o.id, async () => {
              const detail = await fetchAdminOrder(o.id);
              setSelectedOrder(detail);
            })
          }
        >
          Details
        </Button>
        {o.status === "READY" && o.deliveryPartnerId && (
          <Button
            size="sm"
            variant="outline"
            onClick={() =>
              openReasonDialog({
                title: `Release Driver (${o.id.slice(0, 8)}…)`,
                description:
                  "Unassigns the driver on this READY order and re-triggers dispatch.",
                confirmLabel: "Release Driver",
                requireReason: true,
                onConfirm: async (reason) => {
                  await releaseAdminOrderDriver(o.id, reason);
                  setBannerNotice(`Released driver for order ${o.id.slice(0, 8)}…`);
                  await loadOrders();
                },
              })
            }
          >
            Release Driver
          </Button>
        )}
        {o.status !== "DELIVERED" && o.status !== "CANCELLED" && (
          <Button
            size="sm"
            variant="outline"
            onClick={() =>
              openReasonDialog({
                title: `Force Cancel (${o.id.slice(0, 8)}…)`,
                description:
                  "Cancels the order, initiates refund if paid, and frees any assigned driver.",
                confirmLabel: "Force Cancel Order",
                requireReason: true,
                onConfirm: async (reason) => {
                  await forceCancelAdminOrder(o.id, reason);
                  setBannerNotice(`Force-cancelled order ${o.id.slice(0, 8)}…`);
                  await loadOrders();
                },
              })
            }
            className="border-[var(--danger)] text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
          >
            Force Cancel
          </Button>
        )}
      </>
    );
  }
}

function MetricCard({
  label,
  value,
  helpText,
}: {
  label: string;
  value: string;
  helpText: string;
}) {
  return (
    <Card>
      <CardContent className="space-y-1.5">
        <p className="text-xs font-medium text-[var(--muted)]">{label}</p>
        <p className="text-xl font-bold text-[var(--foreground)]">{value}</p>
        <p className="text-[11px] leading-snug text-[var(--muted)]">{helpText}</p>
      </CardContent>
    </Card>
  );
}

function BarBreakdownCard({
  title,
  entries,
  emptyMessage,
}: {
  title: string;
  entries: [string, number][];
  emptyMessage: string;
}) {
  const maxVal = entries.reduce((acc, [, v]) => Math.max(acc, v), 0);
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">{title}</CardTitle>
      </CardHeader>
      <CardContent>
        {entries.length === 0 ? (
          <p className="text-sm text-[var(--muted)]">{emptyMessage}</p>
        ) : (
          <ul className="space-y-3 text-sm">
            {entries.map(([label, count]) => {
              const widthPct = maxVal > 0 ? Math.max(4, Math.round((count / maxVal) * 100)) : 0;
              return (
                <li key={label} className="space-y-1">
                  <div className="flex items-center justify-between text-xs">
                    <span className="font-medium text-[var(--muted)]">{label}</span>
                    <span className="font-semibold text-[var(--foreground)]">{count}</span>
                  </div>
                  <div
                    aria-hidden="true"
                    className="h-2.5 w-full overflow-hidden rounded-full bg-[var(--surface-muted)]"
                  >
                    <div
                      className="h-full rounded-full bg-[var(--accent)]"
                      style={{ width: `${widthPct}%` }}
                    />
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}

function PaginationBar({
  page,
  totalPages,
  first,
  last,
  onPageChange,
}: {
  page: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  onPageChange: (nextPage: number) => void;
}) {
  if (totalPages <= 1) return null;
  return (
    <div className="flex items-center justify-between pt-2 text-xs text-[var(--muted)]">
      <span>
        Page {page + 1} of {totalPages}
      </span>
      <div className="flex gap-2">
        <Button
          size="sm"
          variant="outline"
          disabled={first}
          onClick={() => onPageChange(Math.max(0, page - 1))}
        >
          <ChevronLeft className="h-4 w-4" aria-hidden="true" />
          Previous
        </Button>
        <Button
          size="sm"
          variant="outline"
          disabled={last}
          onClick={() => onPageChange(page + 1)}
        >
          Next
          <ChevronRight className="h-4 w-4" aria-hidden="true" />
        </Button>
      </div>
    </div>
  );
}
