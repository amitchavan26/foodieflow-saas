"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { AlertCircle, CheckCircle, Clock, Loader2, Store, XCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  fetchMe,
  fetchOnboardingStatus,
  onboardRestaurant,
  type OwnerRestaurant,
  type UserMeResponse,
} from "@/lib/api";
import { getToken } from "@/lib/auth";

export default function PartnerRestaurantPage() {
  const router = useRouter();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [me, setMe] = useState<UserMeResponse | null>(null);
  const [application, setApplication] = useState<OwnerRestaurant | null>(null);

  const [name, setName] = useState("");
  const [cuisine, setCuisine] = useState("");
  const [description, setDescription] = useState("");
  const [phone, setPhone] = useState("");
  const [addressLine, setAddressLine] = useState("");
  const [latitude, setLatitude] = useState("40.7128");
  const [longitude, setLongitude] = useState("-74.0060");
  const [prepTimeMinutes, setPrepTimeMinutes] = useState("25");
  const [deliveryRadiusMeters, setDeliveryRadiusMeters] = useState("5000");
  const [submitting, setSubmitting] = useState(false);
  const [reapplying, setReapplying] = useState(false);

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
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load partner status");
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
    setSubmitting(true);
    try {
      const created = await onboardRestaurant({
        name,
        cuisine,
        description,
        phone,
        addressLine,
        latitude: Number(latitude),
        longitude: Number(longitude),
        prepTimeMinutes: Number(prepTimeMinutes),
        deliveryRadiusMeters: Number(deliveryRadiusMeters),
      });
      setApplication(created);
      setReapplying(false);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to submit application");
    } finally {
      setSubmitting(false);
    }
  };

  if (loading) {
    return (
      <main className="flex min-h-screen items-center justify-center bg-gray-50 p-6">
        <Loader2 className="h-8 w-8 animate-spin text-orange-600" />
      </main>
    );
  }

  if (me?.role === "RESTAURANT_OWNER") {
    return (
      <main className="min-h-screen bg-gray-50 p-6">
        <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 shadow-sm text-center">
          <CheckCircle className="mx-auto mb-4 h-12 w-12 text-green-600" />
          <h1 className="text-2xl font-bold text-gray-900">Your Restaurant Is Approved</h1>
          <p className="mt-2 text-gray-600">
            Manage your storefront, categories, and menu items from your owner dashboard.
          </p>
          <Link href="/owner" className="mt-6 inline-block">
            <Button variant="primary">Go to Owner Dashboard</Button>
          </Link>
        </div>
      </main>
    );
  }

  if (application && !reapplying) {
    if (application.status === "REJECTED") {
      return (
        <main className="min-h-screen bg-gray-50 p-6">
          <div className="mx-auto max-w-xl rounded-xl border border-red-200 bg-white p-8 shadow-sm">
            <div className="flex items-center gap-3">
              <XCircle className="h-8 w-8 text-red-600" />
              <div>
                <h1 className="text-2xl font-bold text-gray-900">{application.name}</h1>
                <span className="mt-1 inline-block rounded-full bg-red-100 px-3 py-0.5 text-xs font-semibold text-red-800">
                  {application.status}
                </span>
              </div>
            </div>
            <p className="mt-4 text-sm text-gray-700">
              Your restaurant application was rejected by an administrator.
            </p>
            {application.rejectionReason && (
              <div className="mt-3 rounded-md bg-red-50 p-3 text-sm text-red-800">
                <span className="font-semibold">Reason: </span>
                {application.rejectionReason}
              </div>
            )}
            <Button
              type="button"
              variant="primary"
              className="mt-6"
              onClick={() => {
                setName(application.name || "");
                setCuisine(application.cuisine || "");
                setDescription(application.description || "");
                setPhone(application.phone || "");
                setAddressLine(application.addressLine || "");
                setLatitude(String(application.latitude ?? "40.7128"));
                setLongitude(String(application.longitude ?? "-74.0060"));
                setPrepTimeMinutes(String(application.prepTimeMinutes ?? 25));
                setDeliveryRadiusMeters(String(application.deliveryRadiusMeters ?? 5000));
                setReapplying(true);
              }}
            >
              Apply Again
            </Button>
          </div>
        </main>
      );
    }

    return (
      <main className="min-h-screen bg-gray-50 p-6">
        <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 shadow-sm">
          <div className="flex items-center gap-3">
            <Clock className="h-8 w-8 text-amber-600" />
            <div>
              <h1 className="text-2xl font-bold text-gray-900">{application.name}</h1>
              <span className="mt-1 inline-block rounded-full bg-amber-100 px-3 py-0.5 text-xs font-semibold text-amber-800">
                {application.status}
              </span>
            </div>
          </div>
          <p className="mt-4 text-sm text-gray-600">
            Your restaurant application has been received and is awaiting admin approval.
          </p>
          <dl className="mt-6 space-y-2 border-t pt-4 text-sm text-gray-700">
            <div><span className="font-medium">Cuisine:</span> {application.cuisine || "—"}</div>
            <div><span className="font-medium">Address:</span> {application.addressLine}</div>
            <div><span className="font-medium">Phone:</span> {application.phone}</div>
          </dl>
        </div>
      </main>
    );
  }

  return (
    <main className="min-h-screen bg-gray-50 p-6">
      <div className="mx-auto max-w-2xl rounded-xl border bg-white p-8 shadow-sm">
        <div className="mb-6 flex items-center gap-3">
          <Store className="h-7 w-7 text-orange-600" />
          <div>
            <h1 className="text-2xl font-bold text-gray-900">Partner Your Restaurant</h1>
            <p className="text-sm text-gray-600">
              Submit your restaurant details for review. Approved accounts are promoted to restaurant owners.
            </p>
          </div>
        </div>

        {error && (
          <div className="mb-6 flex items-center rounded-md bg-red-50 p-3 text-sm text-red-700">
            <AlertCircle className="mr-2 h-4 w-4 flex-shrink-0" />
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label className="block text-sm font-medium text-gray-700">Restaurant Name</label>
              <input
                type="text"
                required
                value={name}
                onChange={(e) => setName(e.target.value)}
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
                placeholder="Spice Garden"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700">Cuisine</label>
              <input
                type="text"
                required
                value={cuisine}
                onChange={(e) => setCuisine(e.target.value)}
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
                placeholder="Indian"
              />
            </div>
          </div>

          <div>
            <label className="block text-sm font-medium text-gray-700">Description</label>
            <textarea
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              rows={2}
              className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
              placeholder="Tell customers about your kitchen"
            />
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label className="block text-sm font-medium text-gray-700">Phone</label>
              <input
                type="text"
                required
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
                placeholder="+91 9876543210"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700">Address</label>
              <input
                type="text"
                required
                value={addressLine}
                onChange={(e) => setAddressLine(e.target.value)}
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
                placeholder="123 Main Street"
              />
            </div>
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label className="block text-sm font-medium text-gray-700">Latitude</label>
              <input
                type="number"
                step="any"
                required
                value={latitude}
                onChange={(e) => setLatitude(e.target.value)}
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700">Longitude</label>
              <input
                type="number"
                step="any"
                required
                value={longitude}
                onChange={(e) => setLongitude(e.target.value)}
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
              />
            </div>
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label className="block text-sm font-medium text-gray-700">Prep Time (min)</label>
              <input
                type="number"
                min={5}
                max={180}
                required
                value={prepTimeMinutes}
                onChange={(e) => setPrepTimeMinutes(e.target.value)}
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700">Delivery Radius (m)</label>
              <input
                type="number"
                min={500}
                max={50000}
                required
                value={deliveryRadiusMeters}
                onChange={(e) => setDeliveryRadiusMeters(e.target.value)}
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
              />
            </div>
          </div>

          <Button type="submit" variant="primary" isLoading={submitting} className="w-full">
            Submit Application
          </Button>
        </form>
      </div>
    </main>
  );
}
