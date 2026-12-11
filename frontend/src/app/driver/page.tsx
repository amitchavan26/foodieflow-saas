"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  Bike,
  CheckCircle2,
  LocateFixed,
  Loader2,
  MapPin,
  PackageCheck,
  Power,
  RefreshCw,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import {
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

function formatTime(iso: string | null): string {
  if (!iso) return "—";
  return new Date(iso).toLocaleString("en-IN", {
    day: "numeric",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export default function DriverDashboardPage() {
  const router = useRouter();
  const [profile, setProfile] = useState<DriverProfile | null>(null);
  const [activeOrders, setActiveOrders] = useState<DriverOrder[]>([]);
  const [pastOrders, setPastOrders] = useState<DriverOrder[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [busyAction, setBusyAction] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [latInput, setLatInput] = useState("");
  const [lngInput, setLngInput] = useState("");
  const [locationNotice, setLocationNotice] = useState<string | null>(null);

  const loadAll = useCallback(async (silent = false) => {
    if (!silent) {
      setRefreshing(true);
    }
    try {
      const [prof, activePage, pastPage] = await Promise.all([
        fetchDriverProfile(),
        fetchDriverOrders(true, 0, 20),
        fetchDriverOrders(false, 0, 20),
      ]);
      setProfile(prof);
      setActiveOrders(activePage.content);
      setPastOrders(pastPage.content);
      if (prof.latitude != null && prof.longitude != null && latInput === "" && lngInput === "") {
        setLatInput(String(prof.latitude));
        setLngInput(String(prof.longitude));
      }
      setError(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load driver dashboard");
    } finally {
      if (!silent) {
        setRefreshing(false);
      }
    }
  }, [latInput, lngInput]);

  useEffect(() => {
    const token = getToken();
    if (!token) {
      router.push("/login");
      return;
    }

    let cancelled = false;
    Promise.all([
      fetchDriverProfile(),
      fetchDriverOrders(true, 0, 20),
      fetchDriverOrders(false, 0, 20),
    ])
      .then(([prof, activePage, pastPage]) => {
        if (cancelled) return;
        setProfile(prof);
        setActiveOrders(activePage.content);
        setPastOrders(pastPage.content);
        if (prof.latitude != null && prof.longitude != null) {
          setLatInput(String(prof.latitude));
          setLngInput(String(prof.longitude));
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load driver dashboard");
        }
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

  useEffect(() => {
    if (!profile) return;
    const intervalId = setInterval(() => {
      void loadAll(true);
    }, 10_000);
    return () => clearInterval(intervalId);
  }, [profile, loadAll]);

  const handleToggleOnline = async () => {
    if (!profile) return;
    setError(null);
    setBusyAction(true);
    try {
      const targetOnline = profile.status === "OFFLINE";
      const updated = await updateDriverAvailability(targetOnline);
      setProfile(updated);
      await loadAll(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to update availability");
    } finally {
      setBusyAction(false);
    }
  };

  const submitCoordinates = async (lat: number, lng: number) => {
    setError(null);
    setLocationNotice(null);
    setBusyAction(true);
    try {
      const updated = await updateDriverLocation(lat, lng);
      setProfile(updated);
      setLatInput(String(lat));
      setLngInput(String(lng));
      setLocationNotice("Location updated.");
      await loadAll(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to update location");
    } finally {
      setBusyAction(false);
    }
  };

  const handleShareGps = () => {
    if (typeof navigator === "undefined" || !navigator.geolocation) {
      setError("Browser geolocation is unavailable; enter coordinates manually below.");
      return;
    }
    setError(null);
    setLocationNotice("Requesting browser GPS...");
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        void submitCoordinates(pos.coords.latitude, pos.coords.longitude);
      },
      (geoErr) => {
        setLocationNotice(null);
        setError(`Geolocation unavailable (${geoErr.message}). Enter coordinates manually below.`);
      },
      { enableHighAccuracy: true, timeout: 8000 },
    );
  };

  const handleManualLocation = async (e: React.FormEvent) => {
    e.preventDefault();
    const lat = Number(latInput);
    const lng = Number(lngInput);
    if (!Number.isFinite(lat) || lat < -90 || lat > 90 || !Number.isFinite(lng) || lng < -180 || lng > 180) {
      setError("Enter valid coordinates (lat -90..90, lng -180..180).");
      return;
    }
    await submitCoordinates(lat, lng);
  };

  const handlePickup = async (orderId: string) => {
    setError(null);
    setBusyAction(true);
    try {
      await pickupDriverOrder(orderId);
      await loadAll(true);
    } catch (err) {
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
      await loadAll(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to mark order delivered");
    } finally {
      setBusyAction(false);
    }
  };

  if (loading) {
    return (
      <main className="min-h-screen bg-gray-50 p-8 flex items-center justify-center">
        <Loader2 className="h-8 w-8 animate-spin text-orange-600" />
      </main>
    );
  }

  if (!profile) {
    return (
      <main className="min-h-screen bg-gray-50 px-4 py-8 sm:px-6">
        <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 text-center shadow-sm">
          <p className="text-gray-700">{error || "Driver profile not found."}</p>
        </div>
      </main>
    );
  }

  const isOnline = profile.status === "ONLINE";
  const isBusy = profile.status === "BUSY";
  const canPingLocation = isOnline || isBusy;

  return (
    <main className="min-h-screen bg-gray-50 px-4 py-8 sm:px-6">
      <div className="mx-auto max-w-4xl space-y-6">
        <header className="flex flex-col gap-4 rounded-xl border bg-white p-6 shadow-sm sm:flex-row sm:items-center sm:justify-between">
          <div>
            <div className="flex items-center gap-2">
              <Bike className="h-6 w-6 text-orange-600" />
              <h1 className="text-2xl font-bold text-gray-900">Driver Dashboard</h1>
            </div>
            <p className="mt-1 text-sm text-gray-600">
              Status:{" "}
              <span
                className={`font-semibold ${
                  isOnline
                    ? "text-green-700"
                    : isBusy
                      ? "text-orange-700"
                      : "text-gray-800"
                }`}
              >
                {profile.status}
              </span>{" "}
              · Vehicle: {profile.vehicleType} ({profile.licenseNumber})
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Button
              variant="outline"
              onClick={() => void loadAll(false)}
              disabled={refreshing}
            >
              <RefreshCw className={`mr-1.5 h-4 w-4 ${refreshing ? "animate-spin" : ""}`} />
              Refresh
            </Button>
            <Button
              onClick={handleToggleOnline}
              disabled={busyAction || isBusy || profile.status === "SUSPENDED" || profile.status === "PENDING_APPROVAL"}
              variant={isOnline ? "outline" : "primary"}
            >
              <Power className="mr-1.5 h-4 w-4" />
              {isOnline ? "Go Offline" : isBusy ? "Busy on Delivery" : "Go Online"}
            </Button>
          </div>
        </header>

        {error && (
          <div className="flex items-center gap-2 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-700">
            <AlertCircle className="h-4 w-4 flex-shrink-0" />
            <span>{error}</span>
          </div>
        )}

        <section className="rounded-xl border bg-white p-6 shadow-sm space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-lg font-semibold text-gray-900">Live Location</h2>
              <p className="text-sm text-gray-500">
                Only your latest coordinate is stored. Required while ONLINE for nearest-driver dispatch.
              </p>
            </div>
            <Button
              type="button"
              variant="outline"
              onClick={handleShareGps}
              disabled={busyAction || !canPingLocation}
            >
              <LocateFixed className="mr-1.5 h-4 w-4" />
              Share My Location
            </Button>
          </div>

          <div className="rounded-lg bg-gray-50 p-3 text-sm text-gray-700">
            {profile.hasLocation && profile.latitude != null && profile.longitude != null ? (
              <span>
                Latest: <span className="font-mono">{profile.latitude.toFixed(6)}, {profile.longitude.toFixed(6)}</span>{" "}
                · Updated {formatTime(profile.lastLocationAt)}
              </span>
            ) : (
              <span>No location ping recorded yet.</span>
            )}
          </div>

          {locationNotice && (
            <p className="text-sm font-medium text-green-700">{locationNotice}</p>
          )}

          <form onSubmit={handleManualLocation} className="grid gap-3 sm:grid-cols-3 sm:items-end">
            <div>
              <label htmlFor="driverLat" className="block text-xs font-medium text-gray-700">
                Latitude
              </label>
              <input
                id="driverLat"
                type="number"
                step="any"
                required
                value={latInput}
                onChange={(e) => setLatInput(e.target.value)}
                placeholder="12.9716"
                className="mt-1 w-full rounded-md border border-gray-300 bg-white px-3 py-2 text-sm text-gray-900"
              />
            </div>
            <div>
              <label htmlFor="driverLng" className="block text-xs font-medium text-gray-700">
                Longitude
              </label>
              <input
                id="driverLng"
                type="number"
                step="any"
                required
                value={lngInput}
                onChange={(e) => setLngInput(e.target.value)}
                placeholder="77.5946"
                className="mt-1 w-full rounded-md border border-gray-300 bg-white px-3 py-2 text-sm text-gray-900"
              />
            </div>
            <Button type="submit" disabled={busyAction || !canPingLocation}>
              Update Location
            </Button>
          </form>
        </section>

        <section className="space-y-3">
          <h2 className="text-lg font-semibold text-gray-900">Active Delivery Job</h2>
          {activeOrders.length === 0 ? (
            <div className="rounded-xl border bg-white p-8 text-center shadow-sm">
              <p className="text-sm text-gray-600">
                No active delivery assigned right now. Stay ONLINE with a recent location ping to receive jobs.
              </p>
            </div>
          ) : (
            activeOrders.map((job) => (
              <article key={job.orderId} className="rounded-xl border bg-white p-6 shadow-sm space-y-4">
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div className="space-y-1">
                    <span className="inline-flex rounded-full border border-orange-200 bg-orange-50 px-3 py-0.5 text-xs font-semibold text-orange-700">
                      {job.deliveryStatus} · Order {job.orderStatus}
                    </span>
                    <p className="text-base font-semibold text-gray-900">
                      Pickup: {job.restaurantName}
                    </p>
                    <p className="text-sm text-gray-600 flex items-center gap-1.5">
                      <MapPin className="h-3.5 w-3.5" />
                      {job.restaurantAddress}
                    </p>
                    <p className="pt-2 text-base font-semibold text-gray-900">
                      Drop-off for {job.customerFirstName}
                    </p>
                    <p className="text-sm text-gray-600 flex items-center gap-1.5">
                      <MapPin className="h-3.5 w-3.5" />
                      {job.deliveryAddress}
                    </p>
                  </div>
                  <div className="text-right">
                    <p className="text-xl font-bold text-gray-900">
                      ₹{(job.totalAmountInCents / 100).toFixed(2)}
                    </p>
                    <p className="text-xs text-gray-500">Assigned {formatTime(job.assignedAt)}</p>
                  </div>
                </div>

                <div className="flex flex-wrap gap-2">
                  {job.deliveryStatus === "ASSIGNED" && (
                    <Button onClick={() => void handlePickup(job.orderId)} disabled={busyAction}>
                      <PackageCheck className="mr-1.5 h-4 w-4" />
                      Mark Picked Up
                    </Button>
                  )}
                  {job.deliveryStatus === "PICKED_UP" && (
                    <Button onClick={() => void handleDeliver(job.orderId)} disabled={busyAction}>
                      <CheckCircle2 className="mr-1.5 h-4 w-4" />
                      Mark Delivered
                    </Button>
                  )}
                </div>
              </article>
            ))
          )}
        </section>

        <section className="space-y-3">
          <h2 className="text-lg font-semibold text-gray-900">Completed Deliveries</h2>
          {pastOrders.length === 0 ? (
            <div className="rounded-xl border bg-white p-6 text-center text-sm text-gray-500 shadow-sm">
              No completed deliveries yet.
            </div>
          ) : (
            <div className="space-y-2">
              {pastOrders.map((job) => (
                <div
                  key={job.orderId}
                  className="flex flex-wrap items-center justify-between gap-4 rounded-xl border bg-white px-5 py-4 shadow-sm"
                >
                  <div>
                    <p className="font-medium text-gray-900">
                      {job.restaurantName} → {job.customerFirstName}
                    </p>
                    <p className="text-xs text-gray-500">
                      {job.deliveryAddress} · Delivered {formatTime(job.deliveredAt)}
                    </p>
                  </div>
                  <div className="text-right">
                    <span className="inline-flex rounded-full border border-green-200 bg-green-50 px-2.5 py-0.5 text-xs font-medium text-green-700">
                      {job.deliveryStatus}
                    </span>
                    <p className="mt-1 text-sm font-semibold text-gray-900">
                      ₹{(job.totalAmountInCents / 100).toFixed(2)}
                    </p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>
    </main>
  );
}
