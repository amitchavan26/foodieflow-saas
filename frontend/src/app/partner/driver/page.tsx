"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { AlertCircle, Bike, CheckCircle2, Clock, Loader2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  fetchDriverOnboardingStatus,
  fetchMe,
  onboardDriver,
  type DriverProfile,
  type UserMeResponse,
} from "@/lib/api";
import { getToken } from "@/lib/auth";

export default function PartnerDriverPage() {
  const router = useRouter();
  const [me, setMe] = useState<UserMeResponse | null>(null);
  const [profile, setProfile] = useState<DriverProfile | null>(null);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [vehicleType, setVehicleType] = useState("BIKE");
  const [licenseNumber, setLicenseNumber] = useState("");

  useEffect(() => {
    const token = getToken();
    if (!token) {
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
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load application state");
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

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const trimmedLicense = licenseNumber.trim();
    if (!trimmedLicense) {
      setError("License number is required.");
      return;
    }

    setSubmitting(true);
    try {
      const created = await onboardDriver({
        vehicleType,
        licenseNumber: trimmedLicense,
      });
      setProfile(created);
      if (typeof window !== "undefined") {
        window.scrollTo({ top: 0, behavior: "smooth" });
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to submit driver application");
    } finally {
      setSubmitting(false);
    }
  };

  if (loading) {
    return (
      <main className="min-h-screen bg-gray-50 p-8 flex items-center justify-center">
        <Loader2 className="h-8 w-8 animate-spin text-orange-600" />
      </main>
    );
  }

  if (me?.role === "DRIVER" || (profile && profile.status !== "PENDING_APPROVAL")) {
    return (
      <main className="min-h-screen bg-gray-50 px-4 py-8 sm:px-6">
        <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 shadow-sm space-y-4">
          <div className="flex items-center gap-3 text-green-700">
            <CheckCircle2 className="h-7 w-7" />
            <h1 className="text-2xl font-bold text-gray-900">Your Driver Account Is Approved</h1>
          </div>
          {profile && (
            <div className="rounded-lg bg-gray-50 p-4 text-sm text-gray-700 space-y-1">
              <p>
                <span className="font-medium">Status:</span> {profile.status}
              </p>
              <p>
                <span className="font-medium">Vehicle:</span> {profile.vehicleType}
              </p>
              <p>
                <span className="font-medium">License:</span> {profile.licenseNumber}
              </p>
            </div>
          )}
          <Link
            href="/driver"
            className="inline-flex items-center rounded-md bg-orange-600 px-4 py-2 text-sm font-semibold text-white hover:bg-orange-700"
          >
            Go to Driver Dashboard
          </Link>
        </div>
      </main>
    );
  }

  if (profile && profile.status === "PENDING_APPROVAL") {
    return (
      <main className="min-h-screen bg-gray-50 px-4 py-8 sm:px-6">
        <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 shadow-sm space-y-4">
          <div className="flex items-center gap-3 text-amber-700">
            <Clock className="h-7 w-7" />
            <h1 className="text-2xl font-bold text-gray-900">Driver Application Pending</h1>
          </div>
          <p className="text-sm text-gray-600">
            Your delivery partner application has been submitted and is awaiting admin approval.
          </p>
          <div className="rounded-lg border border-amber-200 bg-amber-50 p-4 text-sm text-gray-800 space-y-1">
            <p>
              <span className="font-medium">Status:</span> {profile.status}
            </p>
            <p>
              <span className="font-medium">Vehicle Type:</span> {profile.vehicleType}
            </p>
            <p>
              <span className="font-medium">License Number:</span> {profile.licenseNumber}
            </p>
          </div>
        </div>
      </main>
    );
  }

  if (me && me.role !== "CUSTOMER") {
    return (
      <main className="min-h-screen bg-gray-50 px-4 py-8 sm:px-6">
        <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 shadow-sm space-y-3">
          <h1 className="text-xl font-bold text-gray-900">Driver Onboarding Unavailable</h1>
          <p className="text-sm text-gray-600">
            Only accounts with role CUSTOMER can apply as delivery drivers (your current role is{" "}
            <span className="font-semibold">{me.role}</span>).
          </p>
        </div>
      </main>
    );
  }

  return (
    <main className="min-h-screen bg-gray-50 px-4 py-8 sm:px-6">
      <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 shadow-sm">
        <div className="mb-6 flex items-center gap-3">
          <span className="flex h-10 w-10 items-center justify-center rounded-lg bg-orange-100 text-orange-700">
            <Bike className="h-5 w-5" />
          </span>
          <div>
            <h1 className="text-2xl font-bold text-gray-900">Deliver with FoodieFlow</h1>
            <p className="text-sm text-gray-500">
              Apply to become an approved delivery partner.
            </p>
          </div>
        </div>

        {error && (
          <div className="mb-4 flex items-center gap-2 rounded-md bg-red-50 p-3 text-sm text-red-700">
            <AlertCircle className="h-4 w-4 flex-shrink-0" />
            <span>{error}</span>
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label htmlFor="vehicleType" className="block text-sm font-medium text-gray-700">
              Vehicle Type
            </label>
            <select
              id="vehicleType"
              value={vehicleType}
              onChange={(e) => setVehicleType(e.target.value)}
              className="mt-1 w-full rounded-md border border-gray-300 bg-white px-3 py-2 text-sm text-gray-900"
            >
              <option value="BIKE">Motorbike</option>
              <option value="SCOOTER">Scooter</option>
              <option value="BICYCLE">Bicycle</option>
              <option value="CAR">Car</option>
            </select>
          </div>

          <div>
            <label htmlFor="licenseNumber" className="block text-sm font-medium text-gray-700">
              Driver License Number
            </label>
            <input
              id="licenseNumber"
              type="text"
              required
              maxLength={100}
              value={licenseNumber}
              onChange={(e) => setLicenseNumber(e.target.value)}
              placeholder="e.g., KA01-2026-000123"
              className="mt-1 w-full rounded-md border border-gray-300 bg-white px-3 py-2 text-sm text-gray-900"
            />
          </div>

          <Button type="submit" disabled={submitting} className="w-full">
            {submitting ? "Submitting..." : "Submit Driver Application"}
          </Button>
        </form>
      </div>
    </main>
  );
}
