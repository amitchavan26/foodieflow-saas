"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  CheckCircle2,
  Clock,
  LocateFixed,
  RefreshCw,
  Store,
  XCircle,
} from "lucide-react";
import {
  ApiError,
  fetchMe,
  fetchOnboardingStatus,
  onboardRestaurant,
  type OwnerRestaurant,
  type UserMeResponse,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import { getDefaultCoordinates } from "@/lib/format";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
} from "@/components/ui/card";
import { ErrorState } from "@/components/ui/error-state";
import { Input, Textarea } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { useToast } from "@/components/ui/toast";

export default function PartnerRestaurantPage() {
  const router = useRouter();
  const { showToast } = useToast();
  const defaultCoords = getDefaultCoordinates();

  const [loading, setLoading] = useState(true);
  const [refreshingRole, setRefreshingRole] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [me, setMe] = useState<UserMeResponse | null>(null);
  const [application, setApplication] = useState<OwnerRestaurant | null>(null);

  const [name, setName] = useState("");
  const [cuisine, setCuisine] = useState("");
  const [description, setDescription] = useState("");
  const [phone, setPhone] = useState("");
  const [addressLine, setAddressLine] = useState("");
  const [latitude, setLatitude] = useState(String(defaultCoords.lat));
  const [longitude, setLongitude] = useState(String(defaultCoords.lng));
  const [prepTimeMinutes, setPrepTimeMinutes] = useState("25");
  const [deliveryRadiusMeters, setDeliveryRadiusMeters] = useState("5000");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [locationNotice, setLocationNotice] = useState<string | null>(null);
  const [locating, setLocating] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [reapplying, setReapplying] = useState(false);

  const loadState = useCallback(async () => {
    setError(null);
    try {
      const [profile, existing] = await Promise.all([fetchMe(), fetchOnboardingStatus()]);
      setMe(profile);
      setApplication(existing);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to load partner status");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (!getToken()) {
      router.push("/login");
      return;
    }

    let cancelled = false;
    Promise.all([fetchMe(), fetchOnboardingStatus()])
      .then(([profile, existing]) => {
        if (cancelled) return;
        setMe(profile);
        setApplication(existing);
      })
      .catch((err) => {
        if (cancelled) return;
        if (err instanceof ApiError && err.status === 401) return;
        setError(err instanceof Error ? err.message : "Failed to load partner status");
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

  const handleRefreshRole = async () => {
    setRefreshingRole(true);
    setError(null);
    try {
      const [profile, existing] = await Promise.all([fetchMe(), fetchOnboardingStatus()]);
      setMe(profile);
      setApplication(existing);
      if (typeof window !== "undefined") {
        window.dispatchEvent(new Event("auth-change"));
      }
      showToast({
        variant: profile.role === "RESTAURANT_OWNER" ? "success" : "info",
        title:
          profile.role === "RESTAURANT_OWNER"
            ? "Role refreshed: Restaurant Owner"
            : `Current role: ${profile.role}`,
      });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to refresh account role");
    } finally {
      setRefreshingRole(false);
    }
  };

  const handleUseMyLocation = () => {
    if (typeof navigator === "undefined" || !navigator.geolocation) {
      setLocationNotice("Geolocation is unavailable in this browser. Enter coordinates manually.");
      return;
    }
    setLocating(true);
    setLocationNotice(null);
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setLatitude(pos.coords.latitude.toFixed(6));
        setLongitude(pos.coords.longitude.toFixed(6));
        setLocationNotice("Coordinates filled from browser location.");
        setLocating(false);
      },
      () => {
        setLocationNotice("Location permission denied or unavailable. Enter coordinates manually.");
        setLocating(false);
      },
      { enableHighAccuracy: false, timeout: 8000 },
    );
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setFieldErrors({});

    const nextErrors: Record<string, string> = {};
    if (!name.trim()) nextErrors.name = "Restaurant name is required.";
    if (!cuisine.trim()) nextErrors.cuisine = "Cuisine is required.";
    if (!phone.trim()) nextErrors.phone = "Phone is required.";
    if (!addressLine.trim()) nextErrors.addressLine = "Address is required.";

    const lat = Number(latitude);
    const lng = Number(longitude);
    if (!Number.isFinite(lat) || lat < -90 || lat > 90) {
      nextErrors.latitude = "Latitude must be between -90 and 90.";
    }
    if (!Number.isFinite(lng) || lng < -180 || lng > 180) {
      nextErrors.longitude = "Longitude must be between -180 and 180.";
    }
    const prep = Number(prepTimeMinutes);
    if (!Number.isFinite(prep) || prep < 5 || prep > 180) {
      nextErrors.prepTimeMinutes = "Prep time must be between 5 and 180 minutes.";
    }
    const radius = Number(deliveryRadiusMeters);
    if (!Number.isFinite(radius) || radius < 500 || radius > 50000) {
      nextErrors.deliveryRadiusMeters = "Delivery radius must be between 500 and 50000 meters.";
    }

    if (Object.keys(nextErrors).length > 0) {
      setFieldErrors(nextErrors);
      return;
    }

    setSubmitting(true);
    try {
      const created = await onboardRestaurant({
        name: name.trim(),
        cuisine: cuisine.trim(),
        description: description.trim() || undefined,
        phone: phone.trim(),
        addressLine: addressLine.trim(),
        latitude: lat,
        longitude: lng,
        prepTimeMinutes: prep,
        deliveryRadiusMeters: radius,
      });
      setApplication(created);
      setReapplying(false);
      showToast({ variant: "success", title: "Restaurant application submitted" });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      if (err instanceof ApiError && err.details) {
        setFieldErrors(err.details);
      }
      setError(err instanceof Error ? err.message : "Failed to submit application");
    } finally {
      setSubmitting(false);
    }
  };

  if (loading) {
    return (
      <main className="mx-auto max-w-2xl space-y-5 px-4 py-8 sm:px-6">
        <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
        <Skeleton className="h-96 w-full rounded-[var(--radius-xl)]" />
      </main>
    );
  }

  if (error && !me && !application) {
    return (
      <main className="mx-auto max-w-xl px-4 py-12">
        <ErrorState
          title="Could not load partner status"
          message={error}
          onRetry={() => {
            setLoading(true);
            void loadState();
          }}
        />
      </main>
    );
  }

  if (me?.role === "RESTAURANT_OWNER" || application?.status === "ACTIVE") {
    const roleReady = me?.role === "RESTAURANT_OWNER";
    return (
      <main className="mx-auto max-w-xl px-4 py-10 sm:px-6">
        <Card>
          <CardContent className="space-y-4 p-6 text-center sm:p-8">
            <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-[var(--success-soft)] text-[var(--success-soft-text)]">
              <CheckCircle2 className="h-6 w-6" aria-hidden="true" />
            </div>
            <div className="space-y-1">
              <h1 className="text-2xl font-bold text-[var(--foreground)]">
                Your Restaurant Is Approved
              </h1>
              <p className="text-sm text-[var(--muted)]">
                {roleReady
                  ? "Your account has restaurant owner access. Manage your menu, hours, and live orders from your Owner Dashboard."
                  : "Your application was approved. Refresh your role via /auth/me or sign in again to access the Owner Dashboard."}
              </p>
            </div>
            <div className="flex flex-wrap justify-center gap-3 pt-2">
              {roleReady ? (
                <Link href="/owner" className={buttonVariants({ variant: "primary" })}>
                  Go to Owner Dashboard
                </Link>
              ) : (
                <>
                  <Button
                    variant="primary"
                    isLoading={refreshingRole}
                    onClick={() => void handleRefreshRole()}
                  >
                    <RefreshCw className="h-4 w-4" aria-hidden="true" />
                    Refresh Role
                  </Button>
                  <Link href="/login" className={buttonVariants({ variant: "outline" })}>
                    Log in again
                  </Link>
                </>
              )}
            </div>
          </CardContent>
        </Card>
      </main>
    );
  }

  if (application && !reapplying) {
    if (application.status === "REJECTED") {
      return (
        <main className="mx-auto max-w-xl px-4 py-10 sm:px-6">
          <Card className="border-[var(--danger)]/40">
            <CardContent className="space-y-4 p-6 sm:p-8">
              <div className="flex items-start gap-3">
                <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[var(--danger-soft)] text-[var(--danger-soft-text)]">
                  <XCircle className="h-6 w-6" aria-hidden="true" />
                </div>
                <div className="space-y-1">
                  <h1 className="text-2xl font-bold text-[var(--foreground)]">
                    {application.name}
                  </h1>
                  <Badge variant="danger">{application.status}</Badge>
                </div>
              </div>
              <p className="text-sm text-[var(--muted)]">
                Your restaurant application was rejected by an administrator. Review the reason
                below, update your details, and reapply.
              </p>
              {application.rejectionReason && (
                <div
                  role="alert"
                  className="rounded-[var(--radius-md)] bg-[var(--danger-soft)] p-3 text-sm font-medium text-[var(--danger-soft-text)]"
                >
                  Reason: {application.rejectionReason}
                </div>
              )}
              <div className="flex flex-wrap gap-3 pt-1">
                <Button
                  variant="primary"
                  onClick={() => {
                    setName(application.name || "");
                    setCuisine(application.cuisine || "");
                    setDescription(application.description || "");
                    setPhone(application.phone || "");
                    setAddressLine(application.addressLine || "");
                    setLatitude(String(application.latitude ?? defaultCoords.lat));
                    setLongitude(String(application.longitude ?? defaultCoords.lng));
                    setPrepTimeMinutes(String(application.prepTimeMinutes ?? 25));
                    setDeliveryRadiusMeters(String(application.deliveryRadiusMeters ?? 5000));
                    setFieldErrors({});
                    setError(null);
                    setReapplying(true);
                  }}
                >
                  Apply Again
                </Button>
                <Link href="/" className={buttonVariants({ variant: "outline" })}>
                  Back to Browse
                </Link>
              </div>
            </CardContent>
          </Card>
        </main>
      );
    }

    return (
      <main className="mx-auto max-w-xl px-4 py-10 sm:px-6">
        <Card>
          <CardContent className="space-y-4 p-6 sm:p-8">
            <div className="flex items-start gap-3">
              <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[var(--warning-soft)] text-[var(--warning-soft-text)]">
                <Clock className="h-6 w-6" aria-hidden="true" />
              </div>
              <div className="space-y-1">
                <h1 className="text-2xl font-bold text-[var(--foreground)]">
                  {application.name}
                </h1>
                <Badge variant="warning">{application.status}</Badge>
              </div>
            </div>
            <p className="text-sm text-[var(--muted)]">
              Your restaurant application has been received and is awaiting admin approval.
            </p>
            <dl className="space-y-2 border-t border-[var(--border-subtle)] pt-4 text-sm text-[var(--foreground)]">
              <div>
                <dt className="inline font-medium text-[var(--muted)]">Cuisine: </dt>
                <dd className="inline">{application.cuisine || "—"}</dd>
              </div>
              <div>
                <dt className="inline font-medium text-[var(--muted)]">Address: </dt>
                <dd className="inline">{application.addressLine}</dd>
              </div>
              <div>
                <dt className="inline font-medium text-[var(--muted)]">Phone: </dt>
                <dd className="inline">{application.phone}</dd>
              </div>
            </dl>
            <div className="flex flex-wrap gap-3 pt-2">
              <Button
                variant="outline"
                isLoading={refreshingRole}
                onClick={() => void handleRefreshRole()}
              >
                <RefreshCw className="h-4 w-4" aria-hidden="true" />
                Refresh Status & Role
              </Button>
              <Link href="/" className={buttonVariants({ variant: "ghost" })}>
                Browse Restaurants
              </Link>
            </div>
          </CardContent>
        </Card>
      </main>
    );
  }

  return (
    <main className="mx-auto max-w-2xl px-4 py-8 sm:px-6">
      <Card>
        <CardHeader>
          <div className="flex items-center gap-3">
            <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-[var(--radius-lg)] bg-[var(--accent-soft)] text-[var(--accent-soft-text)]">
              <Store className="h-5 w-5" aria-hidden="true" />
            </span>
            <div>
              <h1 className="text-2xl font-bold text-[var(--foreground)]">
                Partner Your Restaurant
              </h1>
              <CardDescription>
                Submit your restaurant details for review. Approved accounts are promoted to
                restaurant owners.
              </CardDescription>
            </div>
          </div>
        </CardHeader>

        <CardContent>
          {error && (
            <div
              role="alert"
              className="mb-5 flex items-center gap-2 rounded-[var(--radius-md)] bg-[var(--danger-soft)] p-3 text-sm font-medium text-[var(--danger-soft-text)]"
            >
              <AlertCircle className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span>{error}</span>
            </div>
          )}

          <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4" noValidate>
            <div className="grid gap-4 sm:grid-cols-2">
              <Input
                id="partner-rest-name"
                label="Restaurant Name"
                required
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Spice Garden"
                error={fieldErrors.name}
              />
              <Input
                id="partner-rest-cuisine"
                label="Cuisine"
                required
                value={cuisine}
                onChange={(e) => setCuisine(e.target.value)}
                placeholder="Indian"
                error={fieldErrors.cuisine}
              />
            </div>

            <Textarea
              id="partner-rest-desc"
              label="Description"
              rows={2}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Tell customers about your kitchen"
              error={fieldErrors.description}
            />

            <div className="grid gap-4 sm:grid-cols-2">
              <Input
                id="partner-rest-phone"
                label="Phone"
                required
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                placeholder="+91 9876543210"
                error={fieldErrors.phone}
              />
              <Input
                id="partner-rest-address"
                label="Address"
                required
                value={addressLine}
                onChange={(e) => setAddressLine(e.target.value)}
                placeholder="123 FC Road, Pune"
                error={fieldErrors.addressLine}
              />
            </div>

            <div className="space-y-3 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] p-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-sm font-semibold text-[var(--foreground)]">
                  Storefront Coordinates
                </span>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  isLoading={locating}
                  onClick={handleUseMyLocation}
                >
                  <LocateFixed className="h-4 w-4" aria-hidden="true" />
                  Use my location
                </Button>
              </div>
              {locationNotice && (
                <p role="status" className="text-xs font-medium text-[var(--accent-soft-text)]">
                  {locationNotice}
                </p>
              )}
              <div className="grid gap-4 sm:grid-cols-2">
                <Input
                  id="partner-rest-lat"
                  label="Latitude"
                  type="number"
                  step="any"
                  required
                  value={latitude}
                  onChange={(e) => setLatitude(e.target.value)}
                  error={fieldErrors.latitude}
                />
                <Input
                  id="partner-rest-lng"
                  label="Longitude"
                  type="number"
                  step="any"
                  required
                  value={longitude}
                  onChange={(e) => setLongitude(e.target.value)}
                  error={fieldErrors.longitude}
                />
              </div>
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <Input
                id="partner-rest-prep"
                label="Prep Time (min)"
                type="number"
                min={5}
                max={180}
                required
                value={prepTimeMinutes}
                onChange={(e) => setPrepTimeMinutes(e.target.value)}
                error={fieldErrors.prepTimeMinutes}
              />
              <Input
                id="partner-rest-radius"
                label="Delivery Radius (m)"
                type="number"
                min={500}
                max={50000}
                required
                value={deliveryRadiusMeters}
                onChange={(e) => setDeliveryRadiusMeters(e.target.value)}
                error={fieldErrors.deliveryRadiusMeters}
              />
            </div>

            <Button type="submit" variant="primary" isLoading={submitting} className="w-full">
              Submit Application
            </Button>
          </form>
        </CardContent>
      </Card>
    </main>
  );
}
