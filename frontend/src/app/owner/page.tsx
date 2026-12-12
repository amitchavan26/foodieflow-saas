"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  Clock,
  LocateFixed,
  Pause,
  Pencil,
  Play,
  Plus,
  Store,
  Trash2,
} from "lucide-react";
import {
  ApiError,
  createOwnerCategory,
  createOwnerMenuItem,
  deleteOwnerCategory,
  deleteOwnerMenuItem,
  fetchMe,
  fetchOwnerCategories,
  fetchOwnerMenuItems,
  fetchOwnerRestaurant,
  pauseOwnerRestaurant,
  resumeOwnerRestaurant,
  updateOwnerCategory,
  updateOwnerMenuItem,
  updateOwnerRestaurant,
  type MenuCategory,
  type MenuItemDto,
  type OpeningHour,
  type OwnerRestaurant,
  type UserMeResponse,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import { formatINR, parseRupeesToPaise } from "@/lib/format";
import { Badge, type BadgeVariant } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card";
import { Dialog } from "@/components/ui/dialog";
import { EmptyState } from "@/components/ui/empty-state";
import { ErrorState } from "@/components/ui/error-state";
import { Input, Textarea } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { useToast } from "@/components/ui/toast";

const WEEK_DAYS: { dayOfWeek: number; label: string }[] = [
  { dayOfWeek: 1, label: "Monday" },
  { dayOfWeek: 2, label: "Tuesday" },
  { dayOfWeek: 3, label: "Wednesday" },
  { dayOfWeek: 4, label: "Thursday" },
  { dayOfWeek: 5, label: "Friday" },
  { dayOfWeek: 6, label: "Saturday" },
  { dayOfWeek: 7, label: "Sunday" },
];

function buildInitialOpeningHours(existing: OpeningHour[]): OpeningHour[] {
  const byDay = new Map(existing.map((h) => [h.dayOfWeek, h]));
  return WEEK_DAYS.map(({ dayOfWeek }) => {
    const slot = byDay.get(dayOfWeek);
    if (slot) {
      return {
        dayOfWeek,
        openTime: slot.openTime ?? "09:00",
        closeTime: slot.closeTime ?? "22:00",
        closed: slot.closed,
      };
    }
    return {
      dayOfWeek,
      openTime: "09:00",
      closeTime: "22:00",
      closed: false,
    };
  });
}

function restaurantStatusVariant(status: string): BadgeVariant {
  switch (status) {
    case "ACTIVE":
      return "success";
    case "PENDING_APPROVAL":
      return "warning";
    case "REJECTED":
    case "SUSPENDED":
      return "danger";
    default:
      return "neutral";
  }
}

export default function OwnerDashboardPage() {
  const router = useRouter();
  const { showToast } = useToast();

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [me, setMe] = useState<UserMeResponse | null>(null);
  const [restaurant, setRestaurant] = useState<OwnerRestaurant | null>(null);
  const [categories, setCategories] = useState<MenuCategory[]>([]);
  const [items, setItems] = useState<MenuItemDto[]>([]);
  const [savingProfile, setSavingProfile] = useState(false);
  const [togglingPause, setTogglingPause] = useState(false);

  // Profile form state
  const [name, setName] = useState("");
  const [cuisine, setCuisine] = useState("");
  const [description, setDescription] = useState("");
  const [phone, setPhone] = useState("");
  const [addressLine, setAddressLine] = useState("");
  const [latitude, setLatitude] = useState("");
  const [longitude, setLongitude] = useState("");
  const [prepTimeMinutes, setPrepTimeMinutes] = useState("");
  const [deliveryRadiusMeters, setDeliveryRadiusMeters] = useState("");
  const [openingHours, setOpeningHours] = useState<OpeningHour[]>(() =>
    buildInitialOpeningHours([]),
  );
  const [profileFieldErrors, setProfileFieldErrors] = useState<Record<string, string>>({});
  const [hoursError, setHoursError] = useState<string | null>(null);
  const [locationNotice, setLocationNotice] = useState<string | null>(null);
  const [locating, setLocating] = useState(false);

  // Categories state
  const [newCatName, setNewCatName] = useState("");
  const [newCatSort, setNewCatSort] = useState("1");
  const [catErrors, setCatErrors] = useState<Record<string, string>>({});
  const [addingCategory, setAddingCategory] = useState(false);
  const [editingCategory, setEditingCategory] = useState<MenuCategory | null>(null);
  const [editCatName, setEditCatName] = useState("");
  const [editCatSort, setEditCatSort] = useState("1");
  const [editCatError, setEditCatError] = useState<string | null>(null);
  const [savingCategoryEdit, setSavingCategoryEdit] = useState(false);
  const [deleteCategoryTarget, setDeleteCategoryTarget] = useState<MenuCategory | null>(null);
  const [deletingCategory, setDeletingCategory] = useState(false);

  // Menu items state
  const [newItemName, setNewItemName] = useState("");
  const [newItemDesc, setNewItemDesc] = useState("");
  const [newItemPriceRupees, setNewItemPriceRupees] = useState("");
  const [newItemCatId, setNewItemCatId] = useState("");
  const [itemFieldErrors, setItemFieldErrors] = useState<Record<string, string>>({});
  const [addingItem, setAddingItem] = useState(false);

  const [editingItem, setEditingItem] = useState<MenuItemDto | null>(null);
  const [editItemName, setEditItemName] = useState("");
  const [editItemDesc, setEditItemDesc] = useState("");
  const [editItemPriceRupees, setEditItemPriceRupees] = useState("");
  const [editItemCatId, setEditItemCatId] = useState("");
  const [editItemErrors, setEditItemErrors] = useState<Record<string, string>>({});
  const [savingItemEdit, setSavingItemEdit] = useState(false);

  const [deleteItemTarget, setDeleteItemTarget] = useState<MenuItemDto | null>(null);
  const [deletingItem, setDeletingItem] = useState(false);

  useEffect(() => {
    if (!getToken()) {
      router.push("/login");
      return;
    }

    let cancelled = false;
    fetchMe()
      .then(async (profile) => {
        if (cancelled) return;
        setMe(profile);
        if (profile.role !== "RESTAURANT_OWNER") {
          return;
        }
        const rest = await fetchOwnerRestaurant();
        const [cats, menu] = await Promise.all([
          fetchOwnerCategories(rest.id),
          fetchOwnerMenuItems(rest.id),
        ]);
        if (cancelled) return;
        setRestaurant(rest);
        setCategories(cats);
        setItems(menu);
        setName(rest.name);
        setCuisine(rest.cuisine ?? "");
        setDescription(rest.description ?? "");
        setPhone(rest.phone);
        setAddressLine(rest.addressLine);
        setLatitude(String(rest.latitude));
        setLongitude(String(rest.longitude));
        setPrepTimeMinutes(String(rest.prepTimeMinutes));
        setDeliveryRadiusMeters(String(rest.deliveryRadiusMeters));
        setOpeningHours(buildInitialOpeningHours(rest.openingHours ?? []));
      })
      .catch((err) => {
        if (cancelled) return;
        if (err instanceof ApiError && err.status === 401) return;
        setError(err instanceof Error ? err.message : "Failed to load owner dashboard");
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
        setLocationNotice("Coordinates filled from browser location. Save profile to apply.");
        setLocating(false);
      },
      () => {
        setLocationNotice("Location permission was denied or unavailable. Enter coordinates manually.");
        setLocating(false);
      },
      { enableHighAccuracy: false, timeout: 8000 },
    );
  };

  const handleHourChange = (
    dayOfWeek: number,
    patch: Partial<Pick<OpeningHour, "openTime" | "closeTime" | "closed">>,
  ) => {
    setHoursError(null);
    setOpeningHours((prev) =>
      prev.map((slot) => (slot.dayOfWeek === dayOfWeek ? { ...slot, ...patch } : slot)),
    );
  };

  const handleSaveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!restaurant) return;
    setError(null);
    setProfileFieldErrors({});
    setHoursError(null);

    const nextFieldErrors: Record<string, string> = {};
    if (!name.trim()) nextFieldErrors.name = "Restaurant name is required.";
    if (!phone.trim()) nextFieldErrors.phone = "Phone is required.";
    if (!addressLine.trim()) nextFieldErrors.addressLine = "Address is required.";

    const lat = Number(latitude);
    const lng = Number(longitude);
    if (!Number.isFinite(lat) || lat < -90 || lat > 90) {
      nextFieldErrors.latitude = "Latitude must be between -90 and 90.";
    }
    if (!Number.isFinite(lng) || lng < -180 || lng > 180) {
      nextFieldErrors.longitude = "Longitude must be between -180 and 180.";
    }
    const prep = Number(prepTimeMinutes);
    if (!Number.isFinite(prep) || prep < 5 || prep > 180) {
      nextFieldErrors.prepTimeMinutes = "Prep time must be between 5 and 180 minutes.";
    }
    const radius = Number(deliveryRadiusMeters);
    if (!Number.isFinite(radius) || radius < 500 || radius > 50000) {
      nextFieldErrors.deliveryRadiusMeters = "Radius must be between 500 and 50000 meters.";
    }

    for (const slot of openingHours) {
      if (!slot.closed) {
        const dayLabel =
          WEEK_DAYS.find((d) => d.dayOfWeek === slot.dayOfWeek)?.label ??
          `Day ${slot.dayOfWeek}`;
        if (!slot.openTime || !slot.closeTime) {
          setHoursError(`Open and close times are required for ${dayLabel}.`);
          return;
        }
        if (slot.closeTime <= slot.openTime) {
          setHoursError(`Close time must be after open time for ${dayLabel}.`);
          return;
        }
      }
    }

    if (Object.keys(nextFieldErrors).length > 0) {
      setProfileFieldErrors(nextFieldErrors);
      return;
    }

    setSavingProfile(true);
    try {
      const updated = await updateOwnerRestaurant(restaurant.id, {
        name: name.trim(),
        cuisine: cuisine.trim(),
        description: description.trim(),
        phone: phone.trim(),
        addressLine: addressLine.trim(),
        latitude: lat,
        longitude: lng,
        prepTimeMinutes: prep,
        deliveryRadiusMeters: radius,
        openingHours: openingHours.map((slot) => ({
          dayOfWeek: slot.dayOfWeek,
          openTime: slot.closed ? null : slot.openTime,
          closeTime: slot.closed ? null : slot.closeTime,
          closed: slot.closed,
        })),
      });
      setRestaurant(updated);
      setOpeningHours(buildInitialOpeningHours(updated.openingHours ?? []));
      showToast({ variant: "success", title: "Storefront profile saved" });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      if (err instanceof ApiError && err.details) {
        setProfileFieldErrors(err.details);
      }
      setError(err instanceof Error ? err.message : "Failed to update profile");
    } finally {
      setSavingProfile(false);
    }
  };

  const handleTogglePause = async () => {
    if (!restaurant) return;
    setError(null);
    setTogglingPause(true);
    try {
      const updated = restaurant.paused
        ? await resumeOwnerRestaurant(restaurant.id)
        : await pauseOwnerRestaurant(restaurant.id);
      setRestaurant(updated);
      showToast({
        variant: "info",
        title: updated.paused ? "Storefront paused" : "Storefront resumed",
      });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to toggle pause status");
    } finally {
      setTogglingPause(false);
    }
  };

  const handleAddCategory = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!restaurant) return;
    setError(null);
    setCatErrors({});
    if (!newCatName.trim()) {
      setCatErrors({ name: "Category name is required." });
      return;
    }
    setAddingCategory(true);
    try {
      const created = await createOwnerCategory(
        restaurant.id,
        newCatName.trim(),
        Number(newCatSort) || 0,
      );
      setCategories((prev) => [...prev, created]);
      setNewCatName("");
      showToast({ variant: "success", title: `Added category "${created.name}"` });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      if (err instanceof ApiError && err.details) {
        setCatErrors(err.details);
      }
      setError(err instanceof Error ? err.message : "Failed to add category");
    } finally {
      setAddingCategory(false);
    }
  };

  const handleSaveCategoryEdit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!restaurant || !editingCategory) return;
    const trimmed = editCatName.trim();
    if (!trimmed) {
      setEditCatError("Category name is required.");
      return;
    }
    setSavingCategoryEdit(true);
    setEditCatError(null);
    try {
      const updated = await updateOwnerCategory(restaurant.id, editingCategory.id, {
        name: trimmed,
        sortOrder: Number(editCatSort) || 0,
      });
      setCategories((prev) => prev.map((c) => (c.id === updated.id ? updated : c)));
      setEditingCategory(null);
      showToast({ variant: "success", title: "Category updated" });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setEditCatError(err instanceof Error ? err.message : "Failed to rename category");
    } finally {
      setSavingCategoryEdit(false);
    }
  };

  const handleConfirmDeleteCategory = async () => {
    if (!restaurant || !deleteCategoryTarget) return;
    setDeletingCategory(true);
    setError(null);
    try {
      await deleteOwnerCategory(restaurant.id, deleteCategoryTarget.id);
      const deletedId = deleteCategoryTarget.id;
      setCategories((prev) => prev.filter((c) => c.id !== deletedId));
      setItems((prev) =>
        prev.map((item) =>
          item.categoryId === deletedId ? { ...item, categoryId: null } : item,
        ),
      );
      setDeleteCategoryTarget(null);
      showToast({
        variant: "info",
        title: "Category deleted",
        description: "Items in that category are now uncategorised.",
      });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to delete category");
    } finally {
      setDeletingCategory(false);
    }
  };

  const handleAddItem = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!restaurant) return;
    setError(null);
    setItemFieldErrors({});

    const nextErrors: Record<string, string> = {};
    if (!newItemName.trim()) {
      nextErrors.name = "Item name is required.";
    }
    const parsedPrice = parseRupeesToPaise(newItemPriceRupees);
    if (parsedPrice.error) {
      nextErrors.priceInCents = parsedPrice.error;
    }
    if (Object.keys(nextErrors).length > 0) {
      setItemFieldErrors(nextErrors);
      return;
    }

    setAddingItem(true);
    try {
      const created = await createOwnerMenuItem(restaurant.id, {
        name: newItemName.trim(),
        description: newItemDesc.trim() || undefined,
        priceInCents: parsedPrice.paise!,
        categoryId: newItemCatId || null,
        isAvailable: true,
      });
      setItems((prev) => [...prev, created]);
      setNewItemName("");
      setNewItemDesc("");
      setNewItemPriceRupees("");
      showToast({ variant: "success", title: `Added "${created.name}"` });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      if (err instanceof ApiError && err.details) {
        setItemFieldErrors(err.details);
      }
      setError(err instanceof Error ? err.message : "Failed to create menu item");
    } finally {
      setAddingItem(false);
    }
  };

  const handleSaveItemEdit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!restaurant || !editingItem) return;
    setEditItemErrors({});
    const nextErrors: Record<string, string> = {};
    if (!editItemName.trim()) {
      nextErrors.name = "Item name is required.";
    }
    const parsedPrice = parseRupeesToPaise(editItemPriceRupees);
    if (parsedPrice.error) {
      nextErrors.priceInCents = parsedPrice.error;
    }
    if (Object.keys(nextErrors).length > 0) {
      setEditItemErrors(nextErrors);
      return;
    }

    setSavingItemEdit(true);
    try {
      const updated = await updateOwnerMenuItem(restaurant.id, editingItem.id, {
        name: editItemName.trim(),
        description: editItemDesc.trim(),
        priceInCents: parsedPrice.paise!,
        categoryId: editItemCatId || undefined,
        clearCategory: editItemCatId === "",
      });
      setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
      setEditingItem(null);
      showToast({ variant: "success", title: `Updated "${updated.name}"` });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      if (err instanceof ApiError && err.details) {
        setEditItemErrors(err.details);
      } else {
        setEditItemErrors({
          form: err instanceof Error ? err.message : "Failed to update menu item",
        });
      }
    } finally {
      setSavingItemEdit(false);
    }
  };

  const handleToggleAvailability = async (item: MenuItemDto) => {
    if (!restaurant) return;
    setError(null);
    const previousAvailable = item.isAvailable;
    const optimisticAvailable = !previousAvailable;

    setItems((prev) =>
      prev.map((it) => (it.id === item.id ? { ...it, isAvailable: optimisticAvailable } : it)),
    );

    try {
      const updated = await updateOwnerMenuItem(restaurant.id, item.id, {
        isAvailable: optimisticAvailable,
      });
      setItems((prev) => prev.map((it) => (it.id === item.id ? updated : it)));
    } catch (err) {
      setItems((prev) =>
        prev.map((it) => (it.id === item.id ? { ...it, isAvailable: previousAvailable } : it)),
      );
      if (err instanceof ApiError && err.status === 401) return;
      const msg = err instanceof Error ? err.message : "Failed to update availability";
      setError(msg);
      showToast({
        variant: "error",
        title: "Availability update reverted",
        description: msg,
      });
    }
  };

  const handleConfirmDeleteItem = async () => {
    if (!restaurant || !deleteItemTarget) return;
    setDeletingItem(true);
    setError(null);
    try {
      await deleteOwnerMenuItem(restaurant.id, deleteItemTarget.id);
      const deletedId = deleteItemTarget.id;
      setItems((prev) => prev.filter((it) => it.id !== deletedId));
      setDeleteItemTarget(null);
      showToast({ variant: "info", title: "Menu item removed" });
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return;
      setError(err instanceof Error ? err.message : "Failed to delete menu item");
    } finally {
      setDeletingItem(false);
    }
  };

  if (loading) {
    return (
      <main className="mx-auto max-w-5xl space-y-6 px-4 py-8 sm:px-6">
        <Skeleton className="h-28 w-full rounded-[var(--radius-xl)]" />
        <Skeleton className="h-96 w-full rounded-[var(--radius-xl)]" />
      </main>
    );
  }

  if (me && me.role !== "RESTAURANT_OWNER") {
    return (
      <main className="mx-auto max-w-xl px-4 py-12">
        <EmptyState
          icon={<Store className="h-6 w-6" aria-hidden="true" />}
          title="Owner Access Required"
          description={`Your current role is ${me.role}. Apply as a restaurant partner to unlock the owner dashboard.`}
          action={
            me.role === "CUSTOMER" ? (
              <Link href="/partner/restaurant" className={buttonVariants({ variant: "primary" })}>
                Apply or Check Partner Status
              </Link>
            ) : (
              <Link href="/" className={buttonVariants({ variant: "outline" })}>
                Back to Home
              </Link>
            )
          }
        />
      </main>
    );
  }

  if (!restaurant) {
    return (
      <main className="mx-auto max-w-xl px-4 py-12">
        <ErrorState
          title="Restaurant not found"
          message={error || "No restaurant found for your account."}
          action={
            <Link href="/partner/restaurant" className={buttonVariants({ variant: "primary" })}>
              Check onboarding status
            </Link>
          }
        />
      </main>
    );
  }

  const categoryNameById = new Map(categories.map((c) => [c.id, c.name]));

  return (
    <main className="mx-auto max-w-5xl space-y-6 px-4 py-6 sm:px-6 sm:py-8">
      <Card>
        <CardContent className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="space-y-1.5">
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-2xl font-bold text-[var(--foreground)]">{restaurant.name}</h1>
              <Badge variant={restaurantStatusVariant(restaurant.status)}>
                {restaurant.status}
              </Badge>
              <Badge variant={restaurant.paused ? "warning" : "success"}>
                {restaurant.paused ? "Paused" : "Accepting Orders"}
              </Badge>
            </div>
            {restaurant.status === "REJECTED" && restaurant.rejectionReason && (
              <p className="text-sm font-medium text-[var(--danger-soft-text)]">
                Rejection reason: {restaurant.rejectionReason}
              </p>
            )}
            {restaurant.status === "SUSPENDED" && (
              <p className="text-sm font-medium text-[var(--danger-soft-text)]">
                Suspended{restaurant.suspensionReason ? `: ${restaurant.suspensionReason}` : "."}
              </p>
            )}
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Link href="/owner/orders" className={buttonVariants({ variant: "primary" })}>
              Live Order Board
            </Link>
            <Button
              variant={restaurant.paused ? "secondary" : "outline"}
              disabled={togglingPause || restaurant.status === "SUSPENDED"}
              isLoading={togglingPause}
              onClick={() => void handleTogglePause()}
            >
              {restaurant.paused ? (
                <>
                  <Play className="h-4 w-4" aria-hidden="true" />
                  Resume Storefront
                </>
              ) : (
                <>
                  <Pause className="h-4 w-4" aria-hidden="true" />
                  Pause Storefront
                </>
              )}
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
          <CardTitle>Storefront Profile & Opening Hours</CardTitle>
          <CardDescription>
            Update your restaurant details, coordinates, and 7-day schedule.
          </CardDescription>
        </CardHeader>
        <CardContent>
          <form onSubmit={(e) => void handleSaveProfile(e)} className="space-y-5" noValidate>
            <div className="grid gap-4 sm:grid-cols-2">
              <Input
                id="owner-name"
                label="Restaurant Name"
                required
                value={name}
                onChange={(e) => setName(e.target.value)}
                error={profileFieldErrors.name}
              />
              <Input
                id="owner-cuisine"
                label="Cuisine"
                value={cuisine}
                onChange={(e) => setCuisine(e.target.value)}
                error={profileFieldErrors.cuisine}
              />
            </div>

            <Textarea
              id="owner-description"
              label="Description"
              rows={2}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              error={profileFieldErrors.description}
            />

            <div className="grid gap-4 sm:grid-cols-2">
              <Input
                id="owner-phone"
                label="Phone"
                required
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                error={profileFieldErrors.phone}
              />
              <Input
                id="owner-address"
                label="Address"
                required
                value={addressLine}
                onChange={(e) => setAddressLine(e.target.value)}
                error={profileFieldErrors.addressLine}
              />
            </div>

            <div className="space-y-3 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] p-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-sm font-semibold text-[var(--foreground)]">
                  Location & Delivery Settings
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
              <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
                <Input
                  id="owner-lat"
                  label="Latitude"
                  type="number"
                  step="any"
                  required
                  value={latitude}
                  onChange={(e) => setLatitude(e.target.value)}
                  error={profileFieldErrors.latitude}
                />
                <Input
                  id="owner-lng"
                  label="Longitude"
                  type="number"
                  step="any"
                  required
                  value={longitude}
                  onChange={(e) => setLongitude(e.target.value)}
                  error={profileFieldErrors.longitude}
                />
                <Input
                  id="owner-prep"
                  label="Prep Time (min)"
                  type="number"
                  min={5}
                  max={180}
                  required
                  value={prepTimeMinutes}
                  onChange={(e) => setPrepTimeMinutes(e.target.value)}
                  error={profileFieldErrors.prepTimeMinutes}
                />
                <Input
                  id="owner-radius"
                  label="Delivery Radius (m)"
                  type="number"
                  min={500}
                  max={50000}
                  required
                  value={deliveryRadiusMeters}
                  onChange={(e) => setDeliveryRadiusMeters(e.target.value)}
                  error={profileFieldErrors.deliveryRadiusMeters}
                />
              </div>
            </div>

            <div className="space-y-3 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] p-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Clock className="h-4 w-4 text-[var(--accent)]" aria-hidden="true" />
                  <h3 className="text-sm font-semibold text-[var(--foreground)]">
                    Opening Hours (informational)
                  </h3>
                </div>
                <span className="text-xs text-[var(--muted)]">
                  Displayed on storefront; does not block ordering.
                </span>
              </div>

              {hoursError && (
                <p
                  role="alert"
                  className="rounded-[var(--radius-md)] bg-[var(--danger-soft)] px-3 py-2 text-xs font-medium text-[var(--danger-soft-text)]"
                >
                  {hoursError}
                </p>
              )}

              <div className="divide-y divide-[var(--border-subtle)]">
                {WEEK_DAYS.map(({ dayOfWeek, label }) => {
                  const slot =
                    openingHours.find((h) => h.dayOfWeek === dayOfWeek) ?? {
                      dayOfWeek,
                      openTime: "09:00",
                      closeTime: "22:00",
                      closed: false,
                    };
                  return (
                    <div
                      key={dayOfWeek}
                      className="grid items-center gap-3 py-2.5 sm:grid-cols-4"
                    >
                      <span className="text-sm font-medium text-[var(--foreground)]">{label}</span>
                      <label className="inline-flex min-h-[40px] items-center gap-2 text-sm text-[var(--foreground)]">
                        <input
                          type="checkbox"
                          aria-label={`Closed on ${label}`}
                          checked={slot.closed}
                          onChange={(e) =>
                            handleHourChange(dayOfWeek, { closed: e.target.checked })
                          }
                          className="h-4 w-4 rounded border-[var(--border)] accent-[var(--accent)]"
                        />
                        <span>Closed</span>
                      </label>
                      <Input
                        id={`open-${dayOfWeek}`}
                        label={`Open (${label})`}
                        type="time"
                        disabled={slot.closed}
                        value={slot.openTime ?? "09:00"}
                        onChange={(e) =>
                          handleHourChange(dayOfWeek, { openTime: e.target.value })
                        }
                      />
                      <Input
                        id={`close-${dayOfWeek}`}
                        label={`Close (${label})`}
                        type="time"
                        disabled={slot.closed}
                        value={slot.closeTime ?? "22:00"}
                        onChange={(e) =>
                          handleHourChange(dayOfWeek, { closeTime: e.target.value })
                        }
                      />
                    </div>
                  );
                })}
              </div>
            </div>

            <Button type="submit" variant="primary" isLoading={savingProfile}>
              Save Profile
            </Button>
          </form>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Menu Categories</CardTitle>
          <CardDescription>
            Group your dishes. Deleting a category leaves its items uncategorised.
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          <form
            onSubmit={(e) => void handleAddCategory(e)}
            className="grid gap-3 sm:grid-cols-12 sm:items-end"
            noValidate
          >
            <div className="sm:col-span-7">
              <Input
                id="new-cat-name"
                label="Category Name"
                required
                value={newCatName}
                onChange={(e) => setNewCatName(e.target.value)}
                placeholder="e.g., Starters"
                error={catErrors.name}
              />
            </div>
            <div className="sm:col-span-2">
              <Input
                id="new-cat-sort"
                label="Sort Order"
                type="number"
                min={0}
                max={1000}
                value={newCatSort}
                onChange={(e) => setNewCatSort(e.target.value)}
                error={catErrors.sortOrder}
              />
            </div>
            <div className="sm:col-span-3">
              <Button type="submit" variant="primary" isLoading={addingCategory} className="w-full">
                <Plus className="h-4 w-4" aria-hidden="true" />
                Add Category
              </Button>
            </div>
          </form>

          {categories.length === 0 ? (
            <p className="text-sm text-[var(--muted)]">No categories yet.</p>
          ) : (
            <ul className="divide-y divide-[var(--border-subtle)]">
              {categories.map((cat) => (
                <li
                  key={cat.id}
                  className="flex flex-wrap items-center justify-between gap-2 py-3 text-sm"
                >
                  <div>
                    <span className="font-semibold text-[var(--foreground)]">{cat.name}</span>{" "}
                    <span className="text-xs text-[var(--muted)]">(order {cat.sortOrder})</span>
                  </div>
                  <div className="flex items-center gap-2">
                    <Button
                      variant="outline"
                      size="sm"
                      aria-label={`Rename category ${cat.name}`}
                      onClick={() => {
                        setEditingCategory(cat);
                        setEditCatName(cat.name);
                        setEditCatSort(String(cat.sortOrder));
                        setEditCatError(null);
                      }}
                    >
                      <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                      Rename
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label={`Delete category ${cat.name}`}
                      onClick={() => setDeleteCategoryTarget(cat)}
                      className="text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
                    >
                      <Trash2 className="h-4 w-4" aria-hidden="true" />
                      Delete
                    </Button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Menu Items</CardTitle>
          <CardDescription>
            Enter prices in rupees (₹) with up to 2 decimal places (max ₹5,000.00).
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-6">
          <form
            onSubmit={(e) => void handleAddItem(e)}
            className="grid gap-3 sm:grid-cols-2 lg:grid-cols-12 lg:items-end"
            noValidate
          >
            <div className="lg:col-span-3">
              <Input
                id="new-item-name"
                label="Item Name"
                required
                value={newItemName}
                onChange={(e) => setNewItemName(e.target.value)}
                placeholder="Margherita Pizza"
                error={itemFieldErrors.name}
              />
            </div>
            <div className="lg:col-span-3">
              <Input
                id="new-item-desc"
                label="Description"
                value={newItemDesc}
                onChange={(e) => setNewItemDesc(e.target.value)}
                placeholder="Fresh mozzarella and basil"
                error={itemFieldErrors.description}
              />
            </div>
            <div className="lg:col-span-2">
              <Input
                id="new-item-price"
                label="Price (₹)"
                inputMode="decimal"
                required
                value={newItemPriceRupees}
                onChange={(e) => setNewItemPriceRupees(e.target.value)}
                placeholder="299.00"
                error={itemFieldErrors.priceInCents}
              />
            </div>
            <div className="lg:col-span-2">
              <Select
                id="new-item-category"
                label="Category"
                value={newItemCatId}
                onChange={(e) => setNewItemCatId(e.target.value)}
              >
                <option value="">Uncategorised</option>
                {categories.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </Select>
            </div>
            <div className="sm:col-span-2 lg:col-span-2">
              <Button type="submit" variant="primary" isLoading={addingItem} className="w-full">
                <Plus className="h-4 w-4" aria-hidden="true" />
                Add Item
              </Button>
            </div>
          </form>

          {items.length === 0 ? (
            <p className="text-sm text-[var(--muted)]">No menu items yet.</p>
          ) : (
            <div className="divide-y divide-[var(--border-subtle)]">
              {items.map((item) => (
                <div
                  key={item.id}
                  className="flex flex-col gap-3 py-3.5 sm:flex-row sm:items-center sm:justify-between"
                >
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-semibold text-[var(--foreground)]">{item.name}</span>
                      <span className="text-sm font-semibold text-[var(--accent-soft-text)]">
                        {formatINR(item.priceInCents)}
                      </span>
                      <Badge variant={item.isAvailable ? "success" : "neutral"}>
                        {item.isAvailable ? "Available" : "Hidden"}
                      </Badge>
                    </div>
                    <p className="text-xs text-[var(--muted)]">
                      {item.categoryId
                        ? categoryNameById.get(item.categoryId) || "Category"
                        : "Uncategorised"}
                      {item.description ? ` · ${item.description}` : ""}
                    </p>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => void handleToggleAvailability(item)}
                    >
                      {item.isAvailable ? "Mark Unavailable" : "Mark Available"}
                    </Button>
                    <Button
                      variant="outline"
                      size="sm"
                      aria-label={`Edit item ${item.name}`}
                      onClick={() => {
                        setEditingItem(item);
                        setEditItemName(item.name);
                        setEditItemDesc(item.description ?? "");
                        setEditItemPriceRupees((item.priceInCents / 100).toFixed(2));
                        setEditItemCatId(item.categoryId ?? "");
                        setEditItemErrors({});
                      }}
                    >
                      <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                      Edit
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label={`Delete item ${item.name}`}
                      onClick={() => setDeleteItemTarget(item)}
                      className="text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
                    >
                      <Trash2 className="h-4 w-4" aria-hidden="true" />
                      Delete
                    </Button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>

      <Dialog
        open={Boolean(editingCategory)}
        onClose={() => {
          if (!savingCategoryEdit) setEditingCategory(null);
        }}
        title={editingCategory ? `Rename "${editingCategory.name}"` : "Rename category"}
      >
        <form onSubmit={(e) => void handleSaveCategoryEdit(e)} className="space-y-4" noValidate>
          <Input
            id="edit-cat-name"
            label="Category Name"
            required
            value={editCatName}
            onChange={(e) => setEditCatName(e.target.value)}
            error={editCatError ?? undefined}
          />
          <Input
            id="edit-cat-sort"
            label="Sort Order"
            type="number"
            min={0}
            max={1000}
            value={editCatSort}
            onChange={(e) => setEditCatSort(e.target.value)}
          />
          <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
            <Button
              type="button"
              variant="outline"
              disabled={savingCategoryEdit}
              onClick={() => setEditingCategory(null)}
            >
              Cancel
            </Button>
            <Button type="submit" variant="primary" isLoading={savingCategoryEdit}>
              Save Category
            </Button>
          </div>
        </form>
      </Dialog>

      <Dialog
        open={Boolean(deleteCategoryTarget)}
        onClose={() => {
          if (!deletingCategory) setDeleteCategoryTarget(null);
        }}
        title={
          deleteCategoryTarget
            ? `Delete category "${deleteCategoryTarget.name}"?`
            : "Delete category?"
        }
        description="Items in this category will become uncategorised."
      >
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button
            type="button"
            variant="outline"
            disabled={deletingCategory}
            onClick={() => setDeleteCategoryTarget(null)}
          >
            Cancel
          </Button>
          <Button
            type="button"
            variant="danger"
            isLoading={deletingCategory}
            onClick={() => void handleConfirmDeleteCategory()}
          >
            Confirm Delete
          </Button>
        </div>
      </Dialog>

      <Dialog
        open={Boolean(editingItem)}
        onClose={() => {
          if (!savingItemEdit) setEditingItem(null);
        }}
        title={editingItem ? `Edit "${editingItem.name}"` : "Edit menu item"}
      >
        <form onSubmit={(e) => void handleSaveItemEdit(e)} className="space-y-4" noValidate>
          {editItemErrors.form && (
            <p
              role="alert"
              className="rounded-[var(--radius-md)] bg-[var(--danger-soft)] px-3 py-2 text-xs font-medium text-[var(--danger-soft-text)]"
            >
              {editItemErrors.form}
            </p>
          )}
          <Input
            id="edit-item-name"
            label="Item Name"
            required
            value={editItemName}
            onChange={(e) => setEditItemName(e.target.value)}
            error={editItemErrors.name}
          />
          <Textarea
            id="edit-item-desc"
            label="Description"
            rows={2}
            value={editItemDesc}
            onChange={(e) => setEditItemDesc(e.target.value)}
            error={editItemErrors.description}
          />
          <Input
            id="edit-item-price"
            label="Price (₹)"
            inputMode="decimal"
            required
            value={editItemPriceRupees}
            onChange={(e) => setEditItemPriceRupees(e.target.value)}
            error={editItemErrors.priceInCents}
          />
          <Select
            id="edit-item-category"
            label="Category"
            value={editItemCatId}
            onChange={(e) => setEditItemCatId(e.target.value)}
          >
            <option value="">Uncategorised</option>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </Select>
          <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
            <Button
              type="button"
              variant="outline"
              disabled={savingItemEdit}
              onClick={() => setEditingItem(null)}
            >
              Cancel
            </Button>
            <Button type="submit" variant="primary" isLoading={savingItemEdit}>
              Save Item
            </Button>
          </div>
        </form>
      </Dialog>

      <Dialog
        open={Boolean(deleteItemTarget)}
        onClose={() => {
          if (!deletingItem) setDeleteItemTarget(null);
        }}
        title={deleteItemTarget ? `Delete "${deleteItemTarget.name}"?` : "Delete menu item?"}
        description="This soft-deletes the item from your menu so customers can no longer order it."
      >
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button
            type="button"
            variant="outline"
            disabled={deletingItem}
            onClick={() => setDeleteItemTarget(null)}
          >
            Cancel
          </Button>
          <Button
            type="button"
            variant="danger"
            isLoading={deletingItem}
            onClick={() => void handleConfirmDeleteItem()}
          >
            Confirm Delete
          </Button>
        </div>
      </Dialog>
    </main>
  );
}
