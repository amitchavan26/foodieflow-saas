"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  BarChart3,
  Bike,
  CheckCircle,
  ClipboardList,
  Loader2,
  Package,
  RefreshCw,
  Shield,
  Store,
  Users,
  X,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import {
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

type AdminTab = "restaurants" | "drivers" | "users" | "orders" | "metrics" | "audit";

type ReasonDialogState = {
  title: string;
  description: string;
  confirmLabel: string;
  requireReason: boolean;
  onConfirm: (reason: string) => Promise<void>;
};

const formatCurrency = (cents: number) => `₹${(cents / 100).toFixed(2)}`;

const formatDateTime = (iso: string | null) => {
  if (!iso) return "—";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString();
};

export default function AdminConsolePage() {
  const router = useRouter();
  const [authLoading, setAuthLoading] = useState(true);
  const [me, setMe] = useState<UserMeResponse | null>(null);
  const [activeTab, setActiveTab] = useState<AdminTab>("restaurants");
  const [bannerError, setBannerError] = useState<string | null>(null);
  const [bannerNotice, setBannerNotice] = useState<string | null>(null);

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
    const token = getToken();
    if (!token) {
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
        if (!cancelled) {
          setBannerError(err instanceof Error ? err.message : "Failed to verify session");
        }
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
    if (trimmed.length > 300) {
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
      setDialogError(err instanceof Error ? err.message : "Action failed");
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
      setBannerError(err instanceof Error ? err.message : "Action failed");
    } finally {
      setActionBusyId(null);
    }
  };

  if (authLoading) {
    return (
      <main className="flex min-h-screen items-center justify-center bg-gray-50 p-6">
        <Loader2 className="h-8 w-8 animate-spin text-orange-600" />
      </main>
    );
  }

  if (me?.role !== "ADMIN") {
    return (
      <main className="min-h-screen bg-gray-50 p-6">
        <div className="mx-auto max-w-lg rounded-xl border bg-white p-8 text-center shadow-sm">
          <Shield className="mx-auto mb-3 h-10 w-10 text-red-600" />
          <h1 className="text-xl font-bold text-gray-900">Admin Access Required</h1>
          <p className="mt-2 text-sm text-gray-600">
            Your account ({me?.role || "unknown"}) does not have permission to access the Admin Console.
          </p>
          <Link href="/" className="mt-5 inline-block">
            <Button variant="primary">Return Home</Button>
          </Link>
        </div>
      </main>
    );
  }

  const tabs: { id: AdminTab; label: string; icon: React.ReactNode }[] = [
    { id: "restaurants", label: "Restaurants", icon: <Store className="h-4 w-4" /> },
    { id: "drivers", label: "Drivers", icon: <Bike className="h-4 w-4" /> },
    { id: "users", label: "Users", icon: <Users className="h-4 w-4" /> },
    { id: "orders", label: "Orders", icon: <Package className="h-4 w-4" /> },
    { id: "metrics", label: "Metrics", icon: <BarChart3 className="h-4 w-4" /> },
    { id: "audit", label: "Audit Log", icon: <ClipboardList className="h-4 w-4" /> },
  ];

  return (
    <main className="min-h-screen bg-gray-50 px-4 py-6 sm:px-6">
      <div className="mx-auto max-w-6xl space-y-6">
        <header className="flex flex-col gap-3 rounded-xl border bg-white p-5 shadow-sm sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-center gap-3">
            <Shield className="h-7 w-7 text-orange-600" />
            <div>
              <h1 className="text-2xl font-bold text-gray-900">Admin Console</h1>
              <p className="text-sm text-gray-600">
                Signed in as {me.email} — review onboarding, monitor orders, and audit actions.
              </p>
            </div>
          </div>
          <div className="flex flex-wrap gap-2">
            {tabs.map((t) => (
              <button
                key={t.id}
                type="button"
                onClick={() => {
                  setBannerError(null);
                  setBannerNotice(null);
                  setActiveTab(t.id);
                }}
                className={`flex items-center gap-1.5 rounded-lg px-3 py-2 text-sm font-medium transition ${
                  activeTab === t.id
                    ? "bg-orange-600 text-white"
                    : "border border-gray-200 bg-white text-gray-700 hover:bg-gray-50"
                }`}
              >
                {t.icon}
                {t.label}
              </button>
            ))}
          </div>
        </header>

        {bannerError && (
          <div className="flex items-center gap-2 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            <AlertCircle className="h-4 w-4 flex-shrink-0" />
            <span>{bannerError}</span>
          </div>
        )}

        {bannerNotice && (
          <div className="flex items-center gap-2 rounded-lg border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">
            <CheckCircle className="h-4 w-4 flex-shrink-0" />
            <span>{bannerNotice}</span>
          </div>
        )}

        {activeTab === "restaurants" && (
          <section className="rounded-xl border bg-white p-5 shadow-sm">
            <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap items-center gap-2">
                <select
                  aria-label="Filter restaurant status"
                  value={restStatus}
                  onChange={(e) => {
                    setRestPage(0);
                    setRestStatus(e.target.value);
                  }}
                  className="rounded-md border border-gray-300 px-3 py-2 text-sm"
                >
                  <option value="">All statuses</option>
                  <option value="PENDING_APPROVAL">PENDING_APPROVAL</option>
                  <option value="ACTIVE">ACTIVE</option>
                  <option value="REJECTED">REJECTED</option>
                  <option value="SUSPENDED">SUSPENDED</option>
                </select>
                <input
                  type="text"
                  value={restSearch}
                  onChange={(e) => {
                    setRestPage(0);
                    setRestSearch(e.target.value);
                  }}
                  placeholder="Search name/cuisine (2+ chars)"
                  className="rounded-md border border-gray-300 px-3 py-2 text-sm"
                />
              </div>
              <Button variant="outline" className="h-8 px-3 text-xs" onClick={() => void loadRestaurants()}>
                <RefreshCw className="mr-1.5 h-3.5 w-3.5" />
                Refresh
              </Button>
            </div>

            {restLoading ? (
              <div className="flex justify-center py-10">
                <Loader2 className="h-6 w-6 animate-spin text-orange-600" />
              </div>
            ) : !restData || restData.content.length === 0 ? (
              <p className="py-8 text-center text-sm text-gray-500">
                No restaurants match the current filter.
              </p>
            ) : (
              <div className="space-y-3">
                {restData.content.map((r) => (
                  <div
                    key={r.id}
                    className="flex flex-col justify-between gap-3 rounded-lg border p-4 sm:flex-row sm:items-center"
                  >
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <h2 className="font-semibold text-gray-900">{r.name}</h2>
                        <span className="rounded-full bg-gray-100 px-2.5 py-0.5 text-xs font-medium text-gray-800">
                          {r.status}
                        </span>
                        {r.paused && (
                          <span className="rounded-full bg-amber-100 px-2.5 py-0.5 text-xs font-medium text-amber-800">
                            PAUSED
                          </span>
                        )}
                      </div>
                      <p className="mt-1 text-xs text-gray-600">
                        {r.cuisine || "Cuisine unset"} · {r.addressLine}
                      </p>
                      {(r.rejectionReason || r.suspensionReason) && (
                        <p className="mt-1 text-xs text-red-700">
                          Reason: {r.rejectionReason || r.suspensionReason}
                        </p>
                      )}
                    </div>

                    <div className="flex flex-wrap gap-2">
                      {r.status === "PENDING_APPROVAL" && (
                        <>
                          <Button
                            className="h-8 px-3 text-xs"
                            variant="primary"
                            isLoading={actionBusyId === r.id}
                            onClick={() =>
                              void runDirectAction(r.id, async () => {
                                await approveAdminRestaurant(r.id);
                                setBannerNotice(`Approved restaurant "${r.name}".`);
                                await loadRestaurants();
                              })
                            }
                          >
                            Approve
                          </Button>
                          <Button
                            className="h-8 border-red-300 px-3 text-xs text-red-700 hover:bg-red-50"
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
                          >
                            Reject
                          </Button>
                        </>
                      )}
                      {r.status === "ACTIVE" && (
                        <Button
                          className="h-8 border-red-300 px-3 text-xs text-red-700 hover:bg-red-50"
                          variant="outline"
                          onClick={() =>
                            openReasonDialog({
                              title: `Suspend ${r.name}`,
                              description: "Suspended restaurants are hidden from search and cannot take orders.",
                              confirmLabel: "Suspend Restaurant",
                              requireReason: true,
                              onConfirm: async (reason) => {
                                await suspendAdminRestaurant(r.id, reason);
                                setBannerNotice(`Suspended restaurant "${r.name}".`);
                                await loadRestaurants();
                              },
                            })
                          }
                        >
                          Suspend
                        </Button>
                      )}
                      {r.status === "SUSPENDED" && (
                        <Button
                          className="h-8 px-3 text-xs"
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
                    </div>
                  </div>
                ))}

                <PaginationBar
                  page={restData.page}
                  totalPages={restData.totalPages}
                  first={restData.first}
                  last={restData.last}
                  onPageChange={setRestPage}
                />
              </div>
            )}
          </section>
        )}

        {activeTab === "drivers" && (
          <section className="rounded-xl border bg-white p-5 shadow-sm">
            <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
              <select
                aria-label="Filter driver status"
                value={driverStatus}
                onChange={(e) => {
                  setDriverPage(0);
                  setDriverStatus(e.target.value);
                }}
                className="rounded-md border border-gray-300 px-3 py-2 text-sm"
              >
                <option value="">All statuses</option>
                <option value="PENDING_APPROVAL">PENDING_APPROVAL</option>
                <option value="OFFLINE">OFFLINE</option>
                <option value="ONLINE">ONLINE</option>
                <option value="BUSY">BUSY</option>
                <option value="SUSPENDED">SUSPENDED</option>
              </select>
              <Button variant="outline" className="h-8 px-3 text-xs" onClick={() => void loadDrivers()}>
                <RefreshCw className="mr-1.5 h-3.5 w-3.5" />
                Refresh
              </Button>
            </div>

            {driverLoading ? (
              <div className="flex justify-center py-10">
                <Loader2 className="h-6 w-6 animate-spin text-orange-600" />
              </div>
            ) : !driverData || driverData.content.length === 0 ? (
              <p className="py-8 text-center text-sm text-gray-500">No drivers found.</p>
            ) : (
              <div className="space-y-3">
                {driverData.content.map((d) => (
                  <div
                    key={d.id}
                    className="flex flex-col justify-between gap-3 rounded-lg border p-4 sm:flex-row sm:items-center"
                  >
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <h2 className="font-semibold text-gray-900">{d.fullName}</h2>
                        <span className="rounded-full bg-gray-100 px-2.5 py-0.5 text-xs font-medium text-gray-800">
                          {d.status}
                        </span>
                      </div>
                      <p className="mt-1 text-xs text-gray-600">
                        Vehicle: {d.vehicleType} · License: {d.licenseNumber} ·{" "}
                        {d.hasLocation ? "Location pinged" : "No location yet"}
                      </p>
                      {d.suspensionReason && (
                        <p className="mt-1 text-xs text-red-700">Reason: {d.suspensionReason}</p>
                      )}
                    </div>
                    <div className="flex flex-wrap gap-2">
                      {d.status === "PENDING_APPROVAL" && (
                        <Button
                          className="h-8 px-3 text-xs"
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
                          className="h-8 border-red-300 px-3 text-xs text-red-700 hover:bg-red-50"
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
                                setBannerNotice(
                                  updated.warning || `Suspended driver ${d.fullName}.`,
                                );
                                await loadDrivers();
                              },
                            })
                          }
                        >
                          Suspend
                        </Button>
                      )}
                      {d.status === "SUSPENDED" && (
                        <Button
                          className="h-8 px-3 text-xs"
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
                    </div>
                  </div>
                ))}

                <PaginationBar
                  page={driverData.page}
                  totalPages={driverData.totalPages}
                  first={driverData.first}
                  last={driverData.last}
                  onPageChange={setDriverPage}
                />
              </div>
            )}
          </section>
        )}

        {activeTab === "users" && (
          <section className="rounded-xl border bg-white p-5 shadow-sm">
            <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap items-center gap-2">
                <select
                  aria-label="Filter user role"
                  value={userRole}
                  onChange={(e) => {
                    setUserPage(0);
                    setUserRole(e.target.value);
                  }}
                  className="rounded-md border border-gray-300 px-3 py-2 text-sm"
                >
                  <option value="">All roles</option>
                  <option value="CUSTOMER">CUSTOMER</option>
                  <option value="RESTAURANT_OWNER">RESTAURANT_OWNER</option>
                  <option value="DRIVER">DRIVER</option>
                  <option value="ADMIN">ADMIN</option>
                </select>
                <select
                  aria-label="Filter user status"
                  value={userStatus}
                  onChange={(e) => {
                    setUserPage(0);
                    setUserStatus(e.target.value);
                  }}
                  className="rounded-md border border-gray-300 px-3 py-2 text-sm"
                >
                  <option value="">All statuses</option>
                  <option value="ACTIVE">ACTIVE</option>
                  <option value="SUSPENDED">SUSPENDED</option>
                </select>
                <input
                  type="text"
                  value={userSearch}
                  onChange={(e) => {
                    setUserPage(0);
                    setUserSearch(e.target.value);
                  }}
                  placeholder="Search email/name (2+ chars)"
                  className="rounded-md border border-gray-300 px-3 py-2 text-sm"
                />
              </div>
              <Button variant="outline" className="h-8 px-3 text-xs" onClick={() => void loadUsers()}>
                <RefreshCw className="mr-1.5 h-3.5 w-3.5" />
                Refresh
              </Button>
            </div>

            {userLoading ? (
              <div className="flex justify-center py-10">
                <Loader2 className="h-6 w-6 animate-spin text-orange-600" />
              </div>
            ) : !userData || userData.content.length === 0 ? (
              <p className="py-8 text-center text-sm text-gray-500">No users match the filter.</p>
            ) : (
              <div className="space-y-3">
                {userData.content.map((u) => (
                  <div
                    key={u.id}
                    className="flex flex-col justify-between gap-3 rounded-lg border p-4 sm:flex-row sm:items-center"
                  >
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <h2 className="font-semibold text-gray-900">{u.fullName}</h2>
                        <span className="rounded-full bg-blue-50 px-2.5 py-0.5 text-xs font-medium text-blue-800">
                          {u.role}
                        </span>
                        <span
                          className={`rounded-full px-2.5 py-0.5 text-xs font-medium ${
                            u.status === "ACTIVE"
                              ? "bg-green-100 text-green-800"
                              : "bg-red-100 text-red-800"
                          }`}
                        >
                          {u.status}
                        </span>
                      </div>
                      <p className="mt-1 text-xs text-gray-600">
                        {u.email} · Joined {formatDateTime(u.createdAt)}
                      </p>
                    </div>
                    <div className="flex gap-2">
                      {u.role !== "ADMIN" && u.status === "ACTIVE" && (
                        <Button
                          className="h-8 border-red-300 px-3 text-xs text-red-700 hover:bg-red-50"
                          variant="outline"
                          onClick={() =>
                            openReasonDialog({
                              title: `Suspend ${u.email}`,
                              description: "Suspending blocks login and invalidates active JWT requests.",
                              confirmLabel: "Suspend User",
                              requireReason: false,
                              onConfirm: async (reason) => {
                                await suspendAdminUser(u.id, reason || undefined);
                                setBannerNotice(`Suspended user ${u.email}.`);
                                await loadUsers();
                              },
                            })
                          }
                        >
                          Suspend
                        </Button>
                      )}
                      {u.role !== "ADMIN" && u.status === "SUSPENDED" && (
                        <Button
                          className="h-8 px-3 text-xs"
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
                  </div>
                ))}

                <PaginationBar
                  page={userData.page}
                  totalPages={userData.totalPages}
                  first={userData.first}
                  last={userData.last}
                  onPageChange={setUserPage}
                />
              </div>
            )}
          </section>
        )}

        {activeTab === "orders" && (
          <section className="rounded-xl border bg-white p-5 shadow-sm">
            <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
              <select
                aria-label="Filter order status"
                value={orderStatus}
                onChange={(e) => {
                  setOrderPage(0);
                  setOrderStatus(e.target.value);
                }}
                className="rounded-md border border-gray-300 px-3 py-2 text-sm"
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
              </select>
              <Button variant="outline" className="h-8 px-3 text-xs" onClick={() => void loadOrders()}>
                <RefreshCw className="mr-1.5 h-3.5 w-3.5" />
                Refresh
              </Button>
            </div>

            {orderLoading ? (
              <div className="flex justify-center py-10">
                <Loader2 className="h-6 w-6 animate-spin text-orange-600" />
              </div>
            ) : !orderData || orderData.content.length === 0 ? (
              <p className="py-8 text-center text-sm text-gray-500">No orders found.</p>
            ) : (
              <div className="space-y-3">
                {orderData.content.map((o) => (
                  <div
                    key={o.id}
                    className="flex flex-col justify-between gap-3 rounded-lg border p-4 sm:flex-row sm:items-center"
                  >
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-mono text-xs text-gray-500">
                          {o.id.slice(0, 8)}…
                        </span>
                        <span className="font-semibold text-gray-900">{o.restaurantName}</span>
                        <span className="rounded-full bg-gray-100 px-2.5 py-0.5 text-xs font-medium text-gray-800">
                          {o.status}
                        </span>
                        {o.deliveryStatus && (
                          <span className="rounded-full bg-amber-50 px-2.5 py-0.5 text-xs font-medium text-amber-800">
                            Delivery: {o.deliveryStatus}
                          </span>
                        )}
                      </div>
                      <p className="mt-1 text-xs text-gray-600">
                        Customer: {o.customerFirstName} · Total: {formatCurrency(o.totalAmountInCents)}
                        {o.driverFirstName ? ` · Driver: ${o.driverFirstName}` : ""}
                      </p>
                    </div>
                    <div className="flex flex-wrap gap-2">
                      <Button
                        className="h-8 px-3 text-xs"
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
                          className="h-8 px-3 text-xs"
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
                          className="h-8 border-red-300 px-3 text-xs text-red-700 hover:bg-red-50"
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
                        >
                          Force Cancel
                        </Button>
                      )}
                    </div>
                  </div>
                ))}

                <PaginationBar
                  page={orderData.page}
                  totalPages={orderData.totalPages}
                  first={orderData.first}
                  last={orderData.last}
                  onPageChange={setOrderPage}
                />
              </div>
            )}
          </section>
        )}

        {activeTab === "metrics" && (
          <section className="rounded-xl border bg-white p-5 shadow-sm">
            <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
              <div className="flex flex-wrap items-end gap-3">
                <div>
                  <label className="block text-xs font-medium text-gray-600">From</label>
                  <input
                    type="date"
                    value={metricsFrom}
                    onChange={(e) => setMetricsFrom(e.target.value)}
                    className="mt-1 rounded-md border border-gray-300 px-3 py-1.5 text-sm"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-gray-600">To</label>
                  <input
                    type="date"
                    value={metricsTo}
                    onChange={(e) => setMetricsTo(e.target.value)}
                    className="mt-1 rounded-md border border-gray-300 px-3 py-1.5 text-sm"
                  />
                </div>
              </div>
              <Button variant="outline" className="h-8 px-3 text-xs" onClick={() => void loadMetrics()}>
                <RefreshCw className="mr-1.5 h-3.5 w-3.5" />
                Refresh
              </Button>
            </div>

            {metricsLoading ? (
              <div className="flex justify-center py-10">
                <Loader2 className="h-6 w-6 animate-spin text-orange-600" />
              </div>
            ) : !metricsData ? (
              <p className="py-8 text-center text-sm text-gray-500">No metrics loaded.</p>
            ) : (
              <div className="space-y-6">
                <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
                  <MetricCard label="Paid GMV" value={formatCurrency(metricsData.gmvInCents)} />
                  <MetricCard
                    label="Refunded Total"
                    value={formatCurrency(metricsData.refundedTotalInCents)}
                  />
                  <MetricCard
                    label="Active Restaurants"
                    value={String(metricsData.activeRestaurants)}
                  />
                  <MetricCard label="Online Drivers" value={String(metricsData.onlineDrivers)} />
                  <MetricCard label="Busy Drivers" value={String(metricsData.busyDrivers)} />
                </div>

                <div className="grid gap-4 md:grid-cols-2">
                  <div className="rounded-lg border p-4">
                    <h3 className="mb-2 text-sm font-semibold text-gray-900">Orders by Status</h3>
                    <dl className="space-y-1 text-sm">
                      {Object.entries(metricsData.ordersByStatus).length === 0 ? (
                        <p className="text-gray-500">No orders in window.</p>
                      ) : (
                        Object.entries(metricsData.ordersByStatus).map(([k, v]) => (
                          <div key={k} className="flex justify-between">
                            <dt className="text-gray-600">{k}</dt>
                            <dd className="font-semibold text-gray-900">{v}</dd>
                          </div>
                        ))
                      )}
                    </dl>
                  </div>
                  <div className="rounded-lg border p-4">
                    <h3 className="mb-2 text-sm font-semibold text-gray-900">Users by Role</h3>
                    <dl className="space-y-1 text-sm">
                      {Object.entries(metricsData.usersByRole).map(([k, v]) => (
                        <div key={k} className="flex justify-between">
                          <dt className="text-gray-600">{k}</dt>
                          <dd className="font-semibold text-gray-900">{v}</dd>
                        </div>
                      ))}
                    </dl>
                  </div>
                </div>
              </div>
            )}
          </section>
        )}

        {activeTab === "audit" && (
          <section className="rounded-xl border bg-white p-5 shadow-sm">
            <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap gap-2">
                <input
                  type="text"
                  value={auditAction}
                  onChange={(e) => {
                    setAuditPage(0);
                    setAuditAction(e.target.value);
                  }}
                  placeholder="Action filter (e.g. ORDER_FORCE_CANCEL)"
                  className="rounded-md border border-gray-300 px-3 py-2 text-sm"
                />
                <input
                  type="text"
                  value={auditTargetType}
                  onChange={(e) => {
                    setAuditPage(0);
                    setAuditTargetType(e.target.value);
                  }}
                  placeholder="Target type (ORDER, USER, RESTAURANT, DRIVER)"
                  className="rounded-md border border-gray-300 px-3 py-2 text-sm"
                />
              </div>
              <Button variant="outline" className="h-8 px-3 text-xs" onClick={() => void loadAuditLogs()}>
                <RefreshCw className="mr-1.5 h-3.5 w-3.5" />
                Refresh
              </Button>
            </div>

            {auditLoading ? (
              <div className="flex justify-center py-10">
                <Loader2 className="h-6 w-6 animate-spin text-orange-600" />
              </div>
            ) : !auditData || auditData.content.length === 0 ? (
              <p className="py-8 text-center text-sm text-gray-500">No audit log entries found.</p>
            ) : (
              <div className="space-y-2">
                {auditData.content.map((entry) => (
                  <div key={entry.id} className="rounded-lg border p-3 text-xs">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="font-semibold text-gray-900">
                        {entry.action} · {entry.targetType} ({entry.targetId.slice(0, 8)}…)
                      </span>
                      <span className="text-gray-500">{formatDateTime(entry.createdAt)}</span>
                    </div>
                    <p className="mt-1 text-gray-600">
                      Actor: {entry.actorUserId} {entry.reason ? `· Reason: ${entry.reason}` : ""}
                    </p>
                  </div>
                ))}

                <PaginationBar
                  page={auditData.page}
                  totalPages={auditData.totalPages}
                  first={auditData.first}
                  last={auditData.last}
                  onPageChange={setAuditPage}
                />
              </div>
            )}
          </section>
        )}
      </div>

      {selectedOrder && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Order Details"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4"
        >
          <div className="max-h-[85vh] w-full max-w-lg overflow-y-auto rounded-xl bg-white p-6 shadow-xl">
            <div className="flex items-center justify-between border-b pb-3">
              <h2 className="text-lg font-bold text-gray-900">Order {selectedOrder.id}</h2>
              <button
                type="button"
                aria-label="Close order details"
                onClick={() => setSelectedOrder(null)}
                className="rounded p-1 text-gray-500 hover:bg-gray-100"
              >
                <X className="h-5 w-5" />
              </button>
            </div>
            <dl className="mt-4 space-y-1.5 text-sm">
              <div>
                <span className="font-medium">Restaurant:</span> {selectedOrder.restaurantName}
              </div>
              <div>
                <span className="font-medium">Customer:</span> {selectedOrder.customerFirstName}
              </div>
              <div>
                <span className="font-medium">Address:</span> {selectedOrder.deliveryAddress}
              </div>
              <div>
                <span className="font-medium">Status:</span> {selectedOrder.status}
              </div>
              <div>
                <span className="font-medium">Driver:</span>{" "}
                {selectedOrder.driverFirstName || "Unassigned"} (
                {selectedOrder.deliveryStatus || "NONE"})
              </div>
              <div>
                <span className="font-medium">Total:</span>{" "}
                {formatCurrency(selectedOrder.totalAmountInCents)}
              </div>
              {selectedOrder.rejectionReason && (
                <div className="text-red-700">
                  <span className="font-medium">Reason:</span> {selectedOrder.rejectionReason}
                </div>
              )}
              <div className="pt-2 text-xs text-gray-500">
                Created: {formatDateTime(selectedOrder.createdAt)} · Paid:{" "}
                {formatDateTime(selectedOrder.paidAt)} · Ready:{" "}
                {formatDateTime(selectedOrder.readyAt)}
              </div>
            </dl>
            <h3 className="mt-4 text-sm font-semibold text-gray-900">Items</h3>
            <ul className="mt-2 divide-y rounded-lg border text-sm">
              {selectedOrder.items.map((item, idx) => (
                <li key={`${item.name}-${idx}`} className="flex justify-between px-3 py-2">
                  <span>
                    {item.quantity} × {item.name}
                  </span>
                  <span>{formatCurrency(item.priceInCents * item.quantity)}</span>
                </li>
              ))}
            </ul>
          </div>
        </div>
      )}

      {dialog && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={dialog.title}
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4"
        >
          <form
            onSubmit={(e) => void handleDialogSubmit(e)}
            className="w-full max-w-md rounded-xl bg-white p-6 shadow-xl"
          >
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-bold text-gray-900">{dialog.title}</h2>
              <button
                type="button"
                aria-label="Close dialog"
                onClick={() => setDialog(null)}
                className="rounded p-1 text-gray-500 hover:bg-gray-100"
              >
                <X className="h-5 w-5" />
              </button>
            </div>
            <p className="mt-2 text-sm text-gray-600">{dialog.description}</p>
            <div className="mt-4">
              <label htmlFor="admin-reason-input" className="block text-sm font-medium text-gray-700">
                Reason {dialog.requireReason ? "(required)" : "(optional)"}
              </label>
              <textarea
                id="admin-reason-input"
                rows={3}
                maxLength={300}
                value={dialogReason}
                onChange={(e) => setDialogReason(e.target.value)}
                placeholder="Enter reason (max 300 characters)"
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
              />
            </div>
            {dialogError && (
              <p className="mt-2 text-sm text-red-700">{dialogError}</p>
            )}
            <div className="mt-5 flex justify-end gap-2">
              <Button
                type="button"
                variant="outline"
                disabled={dialogSubmitting}
                onClick={() => setDialog(null)}
              >
                Cancel
              </Button>
              <Button type="submit" variant="primary" className="bg-red-600 hover:bg-red-700" isLoading={dialogSubmitting}>
                {dialog.confirmLabel}
              </Button>
            </div>
          </form>
        </div>
      )}
    </main>
  );
}

function MetricCard({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-lg border p-4">
      <p className="text-xs font-medium text-gray-500">{label}</p>
      <p className="mt-1 text-xl font-bold text-gray-900">{value}</p>
    </div>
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
    <div className="flex items-center justify-between pt-2 text-xs text-gray-600">
      <span>
        Page {page + 1} of {totalPages}
      </span>
      <div className="flex gap-2">
        <Button
          className="h-8 px-3 text-xs"
          variant="outline"
          disabled={first}
          onClick={() => onPageChange(Math.max(0, page - 1))}
        >
          Previous
        </Button>
        <Button
          className="h-8 px-3 text-xs"
          variant="outline"
          disabled={last}
          onClick={() => onPageChange(page + 1)}
        >
          Next
        </Button>
      </div>
    </div>
  );
}
