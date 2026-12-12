"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  Bike,
  CheckCircle2,
  Clock,
  RefreshCw,
  XCircle,
} from "lucide-react";
import {
  ApiError,
  fetchDriverOnboardingStatus,
  fetchMe,
  onboardDriver,
  type DriverProfile,
  type UserMeResponse,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
} from "@/components/ui/card";
import { ErrorState } from "@/components/ui/error-state";
import { Input } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { useToast } from "@/components/ui/toast";

export default function PartnerDriverPage() {
  const router = useRouter();
  const { showToast } = useToast();

  const [me, setMe] = useState<UserMeResponse | null>(null);
  const [profile, setProfile] = useState<DriverProfile | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshingRole, setRefreshingRole] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  const [vehicleType, setVehicleType] = useState("BIKE");
  const [licenseNumber, setLicenseNumber] = useState("");

  const loadState = useCallback(async () => {
    setError(null);
    try {
      const [userMe, driverStatus] = await Promise.all([
        fetchMe(),
        fetchDriverOnboardingStatus(),
      ]);
      setMe(userMe);
      setProfile(driverStatus);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to load application state");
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
    Promise.all([fetchMe(), fetchDriverOnboardingStatus()])
      .then(([userMe, driverStatus]) => {
        if (cancelled) return;
        setMe(userMe);
        setProfile(driverStatus);
      })
      .catch((err) => {
        if (cancelled) return;
        if (err instanceof ApiError && err.status === 401) return;
        setError(err instanceof Error ? err.message : "Failed to load application state");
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
      const [userMe, driverStatus] = await Promise.all([
        fetchMe(),
        fetchDriverOnboardingStatus(),
      ]);
      setMe(userMe);
      setProfile(driverStatus);
      if (typeof window !== "undefined") {
        window.dispatchEvent(new Event("auth-change"));
      }
      showToast({
        variant: userMe.role === "DRIVER" ? "success" : "info",
        title:
          userMe.role === "DRIVER"
            ? "Role refreshed: Driver"
            : `Current role: ${userMe.role}`,
      });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to refresh account role");
    } finally {
      setRefreshingRole(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setFieldErrors({});

    const trimmedLicense = licenseNumber.trim();
    const nextErrors: Record<string, string> = {};
    if (!trimmedLicense) {
      nextErrors.licenseNumber = "License number is required.";
    } else if (trimmedLicense.length > 100) {
      nextErrors.licenseNumber = "License number must be 100 characters or fewer.";
    }
    if (!vehicleType) {
      nextErrors.vehicleType = "Vehicle type is required.";
    }

    if (Object.keys(nextErrors).length > 0) {
      setFieldErrors(nextErrors);
      return;
    }

    setSubmitting(true);
    try {
      const created = await onboardDriver({
        vehicleType,
        licenseNumber: trimmedLicense,
      });
      setProfile(created);
      showToast({ variant: "success", title: "Driver application submitted" });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      if (err instanceof ApiError && err.details) {
        setFieldErrors(err.details);
      }
      setError(err instanceof Error ? err.message : "Failed to submit driver application");
    } finally {
      setSubmitting(false);
    }
  };

  if (loading) {
    return (
      <main className="mx-auto max-w-xl space-y-5 px-4 py-8 sm:px-6">
        <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
        <Skeleton className="h-72 w-full rounded-[var(--radius-xl)]" />
      </main>
    );
  }

  if (error && !me && !profile) {
    return (
      <main className="mx-auto max-w-xl px-4 py-12">
        <ErrorState
          title="Could not load driver partner page"
          message={error}
          onRetry={() => {
            setLoading(true);
            void loadState();
          }}
        />
      </main>
    );
  }

  if (profile?.status === "SUSPENDED") {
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
                  Driver Profile Suspended
                </h1>
                <Badge variant="danger">{profile.status}</Badge>
              </div>
            </div>
            <p className="text-sm text-[var(--muted)]">
              Your delivery partner profile is currently suspended. Contact platform support for
              reinstatement.
            </p>
            <Link href="/" className={buttonVariants({ variant: "outline" })}>
              Back to Home
            </Link>
          </CardContent>
        </Card>
      </main>
    );
  }

  if (me?.role === "DRIVER" || (profile && profile.status !== "PENDING_APPROVAL")) {
    const roleReady = me?.role === "DRIVER";
    return (
      <main className="mx-auto max-w-xl px-4 py-10 sm:px-6">
        <Card>
          <CardContent className="space-y-4 p-6 sm:p-8">
            <div className="flex items-start gap-3">
              <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[var(--success-soft)] text-[var(--success-soft-text)]">
                <CheckCircle2 className="h-6 w-6" aria-hidden="true" />
              </div>
              <div className="space-y-1">
                <h1 className="text-2xl font-bold text-[var(--foreground)]">
                  Your Driver Account Is Approved
                </h1>
                {profile && <Badge variant="success">{profile.status}</Badge>}
              </div>
            </div>
            <p className="text-sm text-[var(--muted)]">
              {roleReady
                ? "Head to the Driver Hub to go online, share live location, and accept assigned deliveries."
                : "Your driver profile is approved. Refresh your role via /auth/me or sign in again to unlock the Driver Hub."}
            </p>
            {profile && (
              <dl className="space-y-1 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] p-4 text-sm text-[var(--foreground)]">
                <div>
                  <dt className="inline font-medium text-[var(--muted)]">Status: </dt>
                  <dd className="inline">{profile.status}</dd>
                </div>
                <div>
                  <dt className="inline font-medium text-[var(--muted)]">Vehicle: </dt>
                  <dd className="inline">{profile.vehicleType}</dd>
                </div>
                <div>
                  <dt className="inline font-medium text-[var(--muted)]">License: </dt>
                  <dd className="inline">{profile.licenseNumber}</dd>
                </div>
              </dl>
            )}
            <div className="flex flex-wrap gap-3 pt-1">
              {roleReady ? (
                <Link href="/driver" className={buttonVariants({ variant: "primary" })}>
                  Go to Driver Hub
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

  if (profile && profile.status === "PENDING_APPROVAL") {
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
                  Driver Application Pending
                </h1>
                <Badge variant="warning">{profile.status}</Badge>
              </div>
            </div>
            <p className="text-sm text-[var(--muted)]">
              Your delivery partner application has been submitted and is awaiting admin approval.
            </p>
            <dl className="space-y-1 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] p-4 text-sm text-[var(--foreground)]">
              <div>
                <dt className="inline font-medium text-[var(--muted)]">Vehicle Type: </dt>
                <dd className="inline">{profile.vehicleType}</dd>
              </div>
              <div>
                <dt className="inline font-medium text-[var(--muted)]">License Number: </dt>
                <dd className="inline">{profile.licenseNumber}</dd>
              </div>
            </dl>
            <div className="flex flex-wrap gap-3">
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

  if (me && me.role !== "CUSTOMER") {
    return (
      <main className="mx-auto max-w-xl px-4 py-10 sm:px-6">
        <Card>
          <CardContent className="space-y-3 p-6 sm:p-8">
            <h1 className="text-xl font-bold text-[var(--foreground)]">
              Driver Onboarding Unavailable
            </h1>
            <p className="text-sm text-[var(--muted)]">
              Only accounts with role CUSTOMER can apply as delivery drivers (your current role is{" "}
              <span className="font-semibold text-[var(--foreground)]">{me.role}</span>).
            </p>
            <Link href="/" className={buttonVariants({ variant: "outline" })}>
              Back to Home
            </Link>
          </CardContent>
        </Card>
      </main>
    );
  }

  return (
    <main className="mx-auto max-w-xl px-4 py-8 sm:px-6">
      <Card>
        <CardHeader>
          <div className="flex items-center gap-3">
            <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-[var(--radius-lg)] bg-[var(--accent-soft)] text-[var(--accent-soft-text)]">
              <Bike className="h-5 w-5" aria-hidden="true" />
            </span>
            <div>
              <h1 className="text-2xl font-bold text-[var(--foreground)]">
                Deliver with FoodieFlow
              </h1>
              <CardDescription>Apply to become an approved delivery partner.</CardDescription>
            </div>
          </div>
        </CardHeader>

        <CardContent>
          {error && (
            <div
              role="alert"
              className="mb-4 flex items-center gap-2 rounded-[var(--radius-md)] bg-[var(--danger-soft)] p-3 text-sm font-medium text-[var(--danger-soft-text)]"
            >
              <AlertCircle className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span>{error}</span>
            </div>
          )}

          <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4" noValidate>
            <Select
              id="vehicleType"
              label="Vehicle Type"
              value={vehicleType}
              onChange={(e) => setVehicleType(e.target.value)}
              error={fieldErrors.vehicleType}
            >
              <option value="BIKE">Motorbike</option>
              <option value="SCOOTER">Scooter</option>
              <option value="BICYCLE">Bicycle</option>
              <option value="CAR">Car</option>
            </Select>

            <Input
              id="licenseNumber"
              label="Driver License Number"
              type="text"
              required
              maxLength={100}
              value={licenseNumber}
              onChange={(e) => setLicenseNumber(e.target.value)}
              placeholder="e.g., MH12-2026-000123"
              error={fieldErrors.licenseNumber}
            />

            <Button type="submit" variant="primary" isLoading={submitting} className="w-full">
              Submit Driver Application
            </Button>
          </form>
        </CardContent>
      </Card>
    </main>
  );
}
