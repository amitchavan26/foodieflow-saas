"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  Bike,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  LocateFixed,
  MapPin,
  PackageCheck,
  Power,
  Radio,
  RefreshCw,
} from "lucide-react";
import {
  ApiError,
  deliverDriverOrder,
  fetchDriverOrders,
  fetchDriverProfile,
  pickupDriverOrder,
  updateDriverAvailability,
  updateDriverLocation,
  type DriverOrder,
  type DriverProfile,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import { formatINR, formatLocalDateTime, useIsMounted } from "@/lib/format";
import { Badge, type BadgeVariant } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card";
import { EmptyState } from "@/components/ui/empty-state";
import { ErrorState } from "@/components/ui/error-state";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { useToast } from "@/components/ui/toast";

const LOCATION_PING_THROTTLE_MS = 15_000;
const POLL_INTERVAL_MS = 10_000;
const HISTORY_PAGE_SIZE = 10;

function driverStatusBadge(status: string): BadgeVariant {
  switch (status) {
    case "ONLINE":
      return "success";
    case "BUSY":
      return "accent";
    case "SUSPENDED":
    case "PENDING_APPROVAL":
      return "danger";
    default:
      return "neutral";
  }
}

export default function DriverDashboardPage() {
  const router = useRouter();
  const mounted = useIsMounted();
  const { showToast } = useToast();

  const [profile, setProfile] = useState<DriverProfile | null>(null);
  const [activeOrders, setActiveOrders] = useState<DriverOrder[]>([]);
  const [pastOrders, setPastOrders] = useState<DriverOrder[]>([]);
  const [pastPage, setPastPage] = useState(0);
  const [pastTotalPages, setPastTotalPages] = useState(0);
  const [pastFirst, setPastFirst] = useState(true);
  const [pastLast, setPastLast] = useState(true);

  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [busyAction, setBusyAction] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [latInput, setLatInput] = useState("");
  const [lngInput, setLngInput] = useState("");
  const [coordFieldErrors, setCoordFieldErrors] = useState<{ lat?: string; lng?: string }>({});
  const [locationNotice, setLocationNotice] = useState<string | null>(null);
  const [geoError, setGeoError] = useState<string | null>(null);
  const [sharingStoppedByLogout, setSharingStoppedByLogout] = useState(false);

  const lastPingSentAtRef = useRef<number>(0);
  const watchIdRef = useRef<number | null>(null);

  const clearGeolocationWatch = useCallback(() => {
    if (
      watchIdRef.current !== null &&
      typeof navigator !== "undefined" &&
      navigator.geolocation?.clearWatch
    ) {
      navigator.geolocation.clearWatch(watchIdRef.current);
      watchIdRef.current = null;
    }
  }, []);

  const loadAll = useCallback(
    async (silent = false, targetPastPage = pastPage) => {
      if (!silent) {
        setRefreshing(true);
      }
      try {
        const [prof, activePage, pastRes] = await Promise.all([
          fetchDriverProfile(),
          fetchDriverOrders(true, 0, 20),
          fetchDriverOrders(false, targetPastPage, HISTORY_PAGE_SIZE),
        ]);
        setProfile(prof);
        setActiveOrders(activePage.content);
        setPastOrders(pastRes.content);
        setPastPage(pastRes.page);
        setPastTotalPages(pastRes.totalPages);
        setPastFirst(pastRes.first);
        setPastLast(pastRes.last);
        if (prof.latitude != null && prof.longitude != null) {
          setLatInput((prev) => (prev === "" ? String(prof.latitude) : prev));
          setLngInput((prev) => (prev === "" ? String(prof.longitude) : prev));
        }
        setError(null);
      } catch (err) {
        if (err instanceof ApiError && err.status === 401) return;
        setError(err instanceof Error ? err.message : "Failed to load driver dashboard");
      } finally {
        if (!silent) {
          setRefreshing(false);
        }
      }
    },
    [pastPage],
  );

  useEffect(() => {
    if (!getToken()) {
      router.push("/login");
      return;
    }

    let cancelled = false;
    Promise.all([
      fetchDriverProfile(),
      fetchDriverOrders(true, 0, 20),
      fetchDriverOrders(false, 0, HISTORY_PAGE_SIZE),
    ])
      .then(([prof, activePage, pastRes]) => {
        if (cancelled) return;
        setProfile(prof);
        setActiveOrders(activePage.content);
        setPastOrders(pastRes.content);
        setPastPage(pastRes.page);
        setPastTotalPages(pastRes.totalPages);
        setPastFirst(pastRes.first);
        setPastLast(pastRes.last);
        if (prof.latitude != null && prof.longitude != null) {
          setLatInput(String(prof.latitude));
          setLngInput(String(prof.longitude));
        }
      })
      .catch((err) => {
        if (cancelled) return;
        if (err instanceof ApiError && err.status === 401) return;
        setError(err instanceof Error ? err.message : "Failed to load driver dashboard");
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [router]);

  // Stop location sharing on logout / token removal
  useEffect(() => {
    const handleAuthChange = () => {
      if (!getToken()) {
        clearGeolocationWatch();
        setSharingStoppedByLogout(true);
      }
    };
    window.addEventListener("auth-change", handleAuthChange);
    window.addEventListener("storage", handleAuthChange);
    return () => {
      window.removeEventListener("auth-change", handleAuthChange);
      window.removeEventListener("storage", handleAuthChange);
    };
  }, [clearGeolocationWatch]);

  // 10s polling paused while tab is hidden
  useEffect(() => {
    if (!profile) return;
    const intervalId = window.setInterval(() => {
      if (document.visibilityState !== "hidden") {
        void loadAll(true, pastPage);
      }
    }, POLL_INTERVAL_MS);

    const handleVisibilityChange = () => {
      if (document.visibilityState === "visible") {
        void loadAll(true, pastPage);
      }
    };
    document.addEventListener("visibilitychange", handleVisibilityChange);

    return () => {
      window.clearInterval(intervalId);
      document.removeEventListener("visibilitychange", handleVisibilityChange);
    };
  }, [profile, pastPage, loadAll]);

  const pushThrottledLocation = useCallback(async (lat: number, lng: number, force = false) => {
    const now = Date.now();
    if (!force && now - lastPingSentAtRef.current < LOCATION_PING_THROTTLE_MS) {
      return;
    }
    lastPingSentAtRef.current = now;
    try {
      const updated = await updateDriverLocation(lat, lng);
      setProfile(updated);
      setLatInput(String(lat));
      setLngInput(String(lng));
      setGeoError(null);
      setLocationNotice("Location updated.");
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to update location");
    }
  }, []);

  // Automatic throttled geolocation sharing ONLY while ONLINE and page is open
  useEffect(() => {
    if (profile?.status !== "ONLINE" || !getToken() || sharingStoppedByLogout) {
      clearGeolocationWatch();
      return;
    }

    if (typeof navigator === "undefined" || !navigator.geolocation) {
      return;
    }

    let cancelled = false;

    const onPosition = (pos: GeolocationPosition) => {
      if (cancelled || document.visibilityState === "hidden") return;
      void pushThrottledLocation(pos.coords.latitude, pos.coords.longitude, false);
    };

    const onGeoError = (err: GeolocationPositionError) => {
      if (cancelled) return;
      if (err.code === 1) {
        setGeoError(
          "Location permission was denied. Enable browser location or enter coordinates manually below.",
        );
      } else {
        setGeoError(
          `Geolocation unavailable (${err.message}). Enter coordinates manually below.`,
        );
      }
    };

    if (typeof navigator.geolocation.watchPosition === "function") {
      watchIdRef.current = navigator.geolocation.watchPosition(onPosition, onGeoError, {
        enableHighAccuracy: true,
        maximumAge: LOCATION_PING_THROTTLE_MS,
      });
    } else if (typeof navigator.geolocation.getCurrentPosition === "function") {
      navigator.geolocation.getCurrentPosition(onPosition, onGeoError, {
        enableHighAccuracy: true,
        timeout: 8000,
      });
    }

    const periodicId = window.setInterval(() => {
      if (
        cancelled ||
        document.visibilityState === "hidden" ||
        typeof navigator.geolocation.getCurrentPosition !== "function"
      ) {
        return;
      }
      navigator.geolocation.getCurrentPosition(onPosition, onGeoError, {
        enableHighAccuracy: true,
        timeout: 8000,
      });
    }, LOCATION_PING_THROTTLE_MS);

    return () => {
      cancelled = true;
      window.clearInterval(periodicId);
      clearGeolocationWatch();
    };
  }, [profile?.status, sharingStoppedByLogout, pushThrottledLocation, clearGeolocationWatch]);

  const handleToggleOnline = async () => {
    if (!profile) return;
    setError(null);
    setBusyAction(true);
    try {
      const targetOnline = profile.status === "OFFLINE";
      if (!targetOnline) {
        clearGeolocationWatch();
      } else {
        setGeoError(null);
        setSharingStoppedByLogout(false);
      }
      const updated = await updateDriverAvailability(targetOnline);
      setProfile(updated);
      showToast({
        variant: "info",
        title: updated.status === "ONLINE" ? "You are now ONLINE" : "You are now OFFLINE",
      });
      await loadAll(true, pastPage);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to update availability");
    } finally {
      setBusyAction(false);
    }
  };

  const handleShareGpsOnce = () => {
    if (typeof navigator === "undefined" || !navigator.geolocation) {
      setGeoError("Browser geolocation is unavailable; enter coordinates manually below.");
      return;
    }
    setGeoError(null);
    setLocationNotice("Requesting browser GPS...");
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        void pushThrottledLocation(pos.coords.latitude, pos.coords.longitude, true);
      },
      (err) => {
        setLocationNotice(null);
        if (err.code === 1) {
          setGeoError(
            "Location permission was denied. Enable browser location or enter coordinates manually below.",
          );
        } else {
          setGeoError(
            `Geolocation unavailable (${err.message}). Enter coordinates manually below.`,
          );
        }
      },
      { enableHighAccuracy: true, timeout: 8000 },
    );
  };

  const handleManualLocation = async (e: React.FormEvent) => {
    e.preventDefault();
    setCoordFieldErrors({});
    setError(null);
    const lat = Number(latInput);
    const lng = Number(lngInput);
    const nextErrs: { lat?: string; lng?: string } = {};
    if (latInput.trim() === "" || !Number.isFinite(lat) || lat < -90 || lat > 90) {
      nextErrs.lat = "Latitude must be between -90 and 90.";
    }
    if (lngInput.trim() === "" || !Number.isFinite(lng) || lng < -180 || lng > 180) {
      nextErrs.lng = "Longitude must be between -180 and 180.";
    }
    if (nextErrs.lat || nextErrs.lng) {
      setCoordFieldErrors(nextErrs);
      return;
    }

    setBusyAction(true);
    try {
      await pushThrottledLocation(lat, lng, true);
      await loadAll(true, pastPage);
    } finally {
      setBusyAction(false);
    }
  };

  const handlePickup = async (orderId: string) => {
    setError(null);
    setBusyAction(true);
    try {
      await pickupDriverOrder(orderId);
      showToast({ variant: "success", title: "Order marked as picked up" });
      await loadAll(true, pastPage);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to pick up order");
    } finally {
      setBusyAction(false);
    }
  };

  const handleDeliver = async (orderId: string) => {
    setError(null);
    setBusyAction(true);
    try {
      await deliverDriverOrder(orderId);
      showToast({ variant: "success", title: "Order delivered!" });
      await loadAll(true, pastPage);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to mark order delivered");
    } finally {
      setBusyAction(false);
    }
  };

  if (loading) {
    return (
      <main className="mx-auto max-w-4xl space-y-5 px-4 py-8 sm:px-6">
        <Skeleton className="h-28 w-full rounded-[var(--radius-xl)]" />
        <Skeleton className="h-56 w-full rounded-[var(--radius-xl)]" />
      </main>
    );
  }

  if (!profile) {
    return (
      <main className="mx-auto max-w-xl px-4 py-12">
        <ErrorState
          title="Driver hub unavailable"
          message={error || "Driver profile not found."}
          action={
            <Link href="/partner/driver" className={buttonVariants({ variant: "primary" })}>
              Check Driver Application
            </Link>
          }
        />
      </main>
    );
  }

  const isOnline = profile.status === "ONLINE";
  const isBusy = profile.status === "BUSY";
  const canPingLocation = isOnline || isBusy;
  const hasGeolocation = typeof navigator !== "undefined" && Boolean(navigator.geolocation);
  const locationSharingActive =
    isOnline && hasGeolocation && !geoError && !sharingStoppedByLogout;

  return (
    <main className="mx-auto max-w-4xl space-y-6 px-4 py-6 sm:px-6 sm:py-8">
      <Card>
        <CardContent className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2.5">
              <Bike className="h-6 w-6 text-[var(--accent)]" aria-hidden="true" />
              <h1 className="text-2xl font-bold text-[var(--foreground)]">Driver Hub</h1>
              <Badge variant={driverStatusBadge(profile.status)}>{profile.status}</Badge>
            </div>
            <p className="text-sm text-[var(--muted)]">
              Vehicle: {profile.vehicleType} ({profile.licenseNumber})
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Button
              variant="outline"
              onClick={() => void loadAll(false, pastPage)}
              disabled={refreshing}
            >
              <RefreshCw
                className={`h-4 w-4 ${refreshing ? "animate-spin" : ""}`}
                aria-hidden="true"
              />
              Refresh
            </Button>
            <Button
              onClick={() => void handleToggleOnline()}
              disabled={
                busyAction ||
                isBusy ||
                profile.status === "SUSPENDED" ||
                profile.status === "PENDING_APPROVAL"
              }
              variant={isOnline ? "outline" : "primary"}
            >
              <Power className="h-4 w-4" aria-hidden="true" />
              {isOnline ? "Go Offline" : isBusy ? "Busy on Delivery" : "Go Online"}
            </Button>
          </div>
        </CardContent>
      </Card>

      {error && (
        <div
          role="alert"
          className="flex items-center gap-2 rounded-[var(--radius-lg)] bg-[var(--danger-soft)] px-4 py-3 text-sm font-medium text-[var(--danger-soft-text)]"
        >
          <AlertCircle className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{error}</span>
        </div>
      )}

      <Card>
        <CardHeader>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <CardTitle>Live Location</CardTitle>
              <CardDescription>
                Only your latest coordinate is stored. Shared only while ONLINE and this page is
                open (throttled to every 15s).
              </CardDescription>
            </div>
            <Button
              type="button"
              variant="outline"
              onClick={handleShareGpsOnce}
              disabled={busyAction || !canPingLocation}
            >
              <LocateFixed className="h-4 w-4" aria-hidden="true" />
              Share My Location
            </Button>
          </div>
        </CardHeader>

        <CardContent className="space-y-4">
          <div
            role="status"
            className="flex flex-wrap items-center justify-between gap-2 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] px-4 py-3 text-sm"
          >
            <span className="inline-flex items-center gap-2 font-medium text-[var(--foreground)]">
              <Radio
                className={`h-4 w-4 ${
                  locationSharingActive
                    ? "text-[var(--success-soft-text)]"
                    : "text-[var(--muted)]"
                }`}
                aria-hidden="true"
              />
              {isOnline && locationSharingActive
                ? "Location sharing is on"
                : isOnline
                  ? "Location sharing is paused (manual coordinates available)"
                  : "Location sharing is off (go ONLINE to share automatically)"}
            </span>
            {profile.hasLocation && profile.latitude != null && profile.longitude != null ? (
              <span className="font-mono text-xs text-[var(--muted)]">
                Latest: {profile.latitude.toFixed(6)}, {profile.longitude.toFixed(6)} · Updated{" "}
                {formatLocalDateTime(profile.lastLocationAt, mounted)}
              </span>
            ) : (
              <span className="text-xs text-[var(--muted)]">No location ping recorded yet.</span>
            )}
          </div>

          {geoError && (
            <div
              role="alert"
              className="rounded-[var(--radius-md)] bg-[var(--warning-soft)] px-3 py-2 text-xs font-medium text-[var(--warning-soft-text)]"
            >
              {geoError}
            </div>
          )}

          {locationNotice && !geoError && (
            <p role="status" className="text-xs font-medium text-[var(--success-soft-text)]">
              {locationNotice}
            </p>
          )}

          <form
            onSubmit={(e) => void handleManualLocation(e)}
            className="grid gap-3 sm:grid-cols-3 sm:items-end"
            noValidate
          >
            <Input
              id="driverLat"
              label="Latitude"
              type="number"
              step="any"
              required
              value={latInput}
              onChange={(e) => setLatInput(e.target.value)}
              placeholder="18.5204"
              error={coordFieldErrors.lat}
            />
            <Input
              id="driverLng"
              label="Longitude"
              type="number"
              step="any"
              required
              value={lngInput}
              onChange={(e) => setLngInput(e.target.value)}
              placeholder="73.8567"
              error={coordFieldErrors.lng}
            />
            <Button type="submit" disabled={busyAction || !canPingLocation}>
              Update Location
            </Button>
          </form>
        </CardContent>
      </Card>

      <section aria-labelledby="driver-active-heading" className="space-y-3">
        <h2 id="driver-active-heading" className="text-lg font-semibold text-[var(--foreground)]">
          Active Delivery Job
        </h2>
        {activeOrders.length === 0 ? (
          <EmptyState
            icon={<Bike className="h-6 w-6" aria-hidden="true" />}
            title="No active delivery assigned"
            description="Stay ONLINE with a recent location ping to receive ready jobs."
          />
        ) : (
          activeOrders.map((job) => (
            <Card key={job.orderId}>
              <CardContent className="space-y-4">
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div className="space-y-1.5">
                    <div className="flex flex-wrap items-center gap-2">
                      <Badge variant="accent">{job.deliveryStatus}</Badge>
                      {job.orderStatus && <Badge variant="info">Order {job.orderStatus}</Badge>}
                    </div>
                    <p className="text-base font-semibold text-[var(--foreground)]">
                      Pickup: {job.restaurantName}
                    </p>
                    <p className="flex items-center gap-1.5 text-sm text-[var(--muted)]">
                      <MapPin className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                      <span>{job.restaurantAddress}</span>
                    </p>
                    <p className="pt-1 text-base font-semibold text-[var(--foreground)]">
                      Drop-off for {job.customerFirstName}
                    </p>
                    <p className="flex items-center gap-1.5 text-sm text-[var(--muted)]">
                      <MapPin className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                      <span>{job.deliveryAddress}</span>
                    </p>
                  </div>
                  <div className="text-left sm:text-right">
                    <p className="text-xl font-bold text-[var(--foreground)]">
                      {formatINR(job.totalAmountInCents)}
                    </p>
                    <p className="text-xs text-[var(--muted)]">
                      Assigned {formatLocalDateTime(job.assignedAt, mounted)}
                    </p>
                  </div>
                </div>

                <div className="flex flex-wrap gap-2">
                  {job.deliveryStatus === "ASSIGNED" && (
                    <Button
                      onClick={() => void handlePickup(job.orderId)}
                      isLoading={busyAction}
                    >
                      <PackageCheck className="h-4 w-4" aria-hidden="true" />
                      Mark Picked Up
                    </Button>
                  )}
                  {job.deliveryStatus === "PICKED_UP" && (
                    <Button
                      onClick={() => void handleDeliver(job.orderId)}
                      isLoading={busyAction}
                    >
                      <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
                      Mark Delivered
                    </Button>
                  )}
                </div>
              </CardContent>
            </Card>
          ))
        )}
      </section>

      <section aria-labelledby="driver-history-heading" className="space-y-3">
        <h2 id="driver-history-heading" className="text-lg font-semibold text-[var(--foreground)]">
          Completed Deliveries
        </h2>
        {pastOrders.length === 0 ? (
          <EmptyState
            title="No completed deliveries yet"
            description="Finished deliveries will appear here with timestamps and totals."
          />
        ) : (
          <div className="space-y-3">
            {pastOrders.map((job) => (
              <Card key={job.orderId}>
                <CardContent className="flex flex-wrap items-center justify-between gap-4">
                  <div className="space-y-1">
                    <p className="font-semibold text-[var(--foreground)]">
                      {job.restaurantName} → {job.customerFirstName}
                    </p>
                    <p className="text-xs text-[var(--muted)]">
                      {job.deliveryAddress} · Delivered{" "}
                      {formatLocalDateTime(job.deliveredAt, mounted)}
                    </p>
                  </div>
                  <div className="text-right">
                    <Badge variant="success">{job.deliveryStatus}</Badge>
                    <p className="mt-1 text-sm font-semibold text-[var(--foreground)]">
                      {formatINR(job.totalAmountInCents)}
                    </p>
                  </div>
                </CardContent>
              </Card>
            ))}

            {pastTotalPages > 1 && (
              <div className="flex items-center justify-between pt-2 text-xs text-[var(--muted)]">
                <span>
                  Page {pastPage + 1} of {pastTotalPages}
                </span>
                <div className="flex gap-2">
                  <Button
                    size="sm"
                    variant="outline"
                    disabled={pastFirst}
                    onClick={() => void loadAll(false, Math.max(0, pastPage - 1))}
                  >
                    <ChevronLeft className="h-4 w-4" aria-hidden="true" />
                    Previous
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    disabled={pastLast}
                    onClick={() => void loadAll(false, pastPage + 1)}
                  >
                    Next
                    <ChevronRight className="h-4 w-4" aria-hidden="true" />
                  </Button>
                </div>
              </div>
            )}
          </div>
        )}
      </section>
    </main>
  );
}
