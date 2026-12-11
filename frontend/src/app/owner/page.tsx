"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { AlertCircle, Loader2, Pause, Play, Plus, Store, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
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
  updateOwnerMenuItem,
  updateOwnerRestaurant,
  type MenuCategory,
  type MenuItemDto,
  type OwnerRestaurant,
  type UserMeResponse,
} from "@/lib/api";
import { getToken } from "@/lib/auth";

export default function OwnerDashboardPage() {
  const router = useRouter();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [me, setMe] = useState<UserMeResponse | null>(null);
  const [restaurant, setRestaurant] = useState<OwnerRestaurant | null>(null);
  const [categories, setCategories] = useState<MenuCategory[]>([]);
  const [items, setItems] = useState<MenuItemDto[]>([]);
  const [savingProfile, setSavingProfile] = useState(false);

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

  // New category state
  const [newCatName, setNewCatName] = useState("");
  const [newCatSort, setNewCatSort] = useState("1");

  // New menu item state
  const [newItemName, setNewItemName] = useState("");
  const [newItemDesc, setNewItemDesc] = useState("");
  const [newItemPriceRupees, setNewItemPriceRupees] = useState("");
  const [newItemCatId, setNewItemCatId] = useState("");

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
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load owner dashboard");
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

  const handleSaveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!restaurant) return;
    setError(null);
    setSavingProfile(true);
    try {
      const updated = await updateOwnerRestaurant(restaurant.id, {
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
      setRestaurant(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to update profile");
    } finally {
      setSavingProfile(false);
    }
  };

  const handleTogglePause = async () => {
    if (!restaurant) return;
    setError(null);
    try {
      const updated = restaurant.paused
        ? await resumeOwnerRestaurant(restaurant.id)
        : await pauseOwnerRestaurant(restaurant.id);
      setRestaurant(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to toggle pause status");
    }
  };

  const handleAddCategory = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!restaurant) return;
    setError(null);
    try {
      const created = await createOwnerCategory(
        restaurant.id,
        newCatName,
        Number(newCatSort) || 0,
      );
      setCategories((prev) => [...prev, created]);
      setNewCatName("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to add category");
    }
  };

  const handleDeleteCategory = async (categoryId: string) => {
    if (!restaurant) return;
    setError(null);
    try {
      await deleteOwnerCategory(restaurant.id, categoryId);
      setCategories((prev) => prev.filter((c) => c.id !== categoryId));
      setItems((prev) =>
        prev.map((item) =>
          item.categoryId === categoryId ? { ...item, categoryId: null } : item,
        ),
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to delete category");
    }
  };

  const handleAddItem = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!restaurant) return;
    setError(null);
    const priceInCents = Math.round(Number(newItemPriceRupees) * 100);
    if (!Number.isFinite(priceInCents) || priceInCents <= 0) {
      setError("Price must be greater than zero");
      return;
    }
    try {
      const created = await createOwnerMenuItem(restaurant.id, {
        name: newItemName,
        description: newItemDesc || undefined,
        priceInCents,
        categoryId: newItemCatId || null,
        isAvailable: true,
      });
      setItems((prev) => [...prev, created]);
      setNewItemName("");
      setNewItemDesc("");
      setNewItemPriceRupees("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to create menu item");
    }
  };

  const handleToggleAvailability = async (item: MenuItemDto) => {
    if (!restaurant) return;
    setError(null);
    try {
      const updated = await updateOwnerMenuItem(restaurant.id, item.id, {
        isAvailable: !item.isAvailable,
      });
      setItems((prev) => prev.map((it) => (it.id === item.id ? updated : it)));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to update availability");
    }
  };

  const handleDeleteItem = async (itemId: string) => {
    if (!restaurant) return;
    setError(null);
    try {
      await deleteOwnerMenuItem(restaurant.id, itemId);
      setItems((prev) => prev.filter((it) => it.id !== itemId));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to delete item");
    }
  };

  if (loading) {
    return (
      <main className="flex min-h-screen items-center justify-center bg-gray-50 p-6">
        <Loader2 className="h-8 w-8 animate-spin text-orange-600" />
      </main>
    );
  }

  if (me && me.role !== "RESTAURANT_OWNER") {
    return (
      <main className="min-h-screen bg-gray-50 p-6">
        <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 text-center shadow-sm">
          <Store className="mx-auto mb-3 h-10 w-10 text-orange-600" />
          <h1 className="text-xl font-bold text-gray-900">Owner Access Required</h1>
          <p className="mt-2 text-sm text-gray-600">
            Your current role is <span className="font-semibold">{me.role}</span>.
          </p>
          {me.role === "CUSTOMER" && (
            <Link href="/partner/restaurant" className="mt-4 inline-block">
              <Button variant="primary">Apply or Check Partner Status</Button>
            </Link>
          )}
        </div>
      </main>
    );
  }

  if (!restaurant) {
    return (
      <main className="min-h-screen bg-gray-50 p-6">
        <div className="mx-auto max-w-xl rounded-xl border bg-white p-8 text-center shadow-sm">
          <p className="text-gray-700">{error || "No restaurant found for your account."}</p>
        </div>
      </main>
    );
  }

  const categoryNameById = new Map(categories.map((c) => [c.id, c.name]));

  return (
    <main className="min-h-screen bg-gray-50 p-6">
      <div className="mx-auto max-w-5xl space-y-8">
        <header className="flex flex-col gap-4 rounded-xl border bg-white p-6 shadow-sm sm:flex-row sm:items-center sm:justify-between">
          <div>
            <h1 className="text-2xl font-bold text-gray-900">{restaurant.name}</h1>
            <p className="mt-1 text-sm text-gray-600">
              Status: <span className="font-semibold">{restaurant.status}</span> ·{" "}
              {restaurant.paused ? (
                <span className="text-red-600 font-semibold">Paused (hidden from customers)</span>
              ) : (
                <span className="text-green-600 font-semibold">Accepting Orders</span>
              )}
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Link
              href="/owner/orders"
              className="inline-flex items-center rounded-md bg-orange-600 px-4 py-2 text-sm font-medium text-white shadow-sm hover:bg-orange-700"
            >
              Live Orders Board
            </Link>
            <Button
              variant={restaurant.paused ? "primary" : "outline"}
              onClick={handleTogglePause}
            >
              {restaurant.paused ? (
                <>
                  <Play className="mr-2 h-4 w-4" /> Resume Storefront
                </>
              ) : (
                <>
                  <Pause className="mr-2 h-4 w-4" /> Pause Storefront
                </>
              )}
            </Button>
          </div>
        </header>

        {error && (
          <div className="flex items-center rounded-md bg-red-50 p-3 text-sm text-red-700">
            <AlertCircle className="mr-2 h-4 w-4 flex-shrink-0" />
            {error}
          </div>
        )}

        <section className="rounded-xl border bg-white p-6 shadow-sm">
          <h2 className="mb-4 text-lg font-semibold text-gray-900">Storefront Profile</h2>
          <form onSubmit={handleSaveProfile} className="space-y-4">
            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <label className="block text-sm font-medium text-gray-700">Name</label>
                <input
                  type="text"
                  required
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
                />
              </div>
              <div>
                <label className="block text-sm font-medium text-gray-700">Cuisine</label>
                <input
                  type="text"
                  value={cuisine}
                  onChange={(e) => setCuisine(e.target.value)}
                  className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
                />
              </div>
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700">Description</label>
              <textarea
                rows={2}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                className="mt-1 w-full rounded-md border border-gray-300 px-3 py-2 text-sm"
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
                />
              </div>
            </div>
            <div className="grid gap-4 sm:grid-cols-4">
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
                <label className="block text-sm font-medium text-gray-700">Radius (m)</label>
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
            <Button type="submit" variant="primary" isLoading={savingProfile}>
              Save Profile
            </Button>
          </form>
        </section>

        <section className="rounded-xl border bg-white p-6 shadow-sm">
          <h2 className="mb-4 text-lg font-semibold text-gray-900">Menu Categories</h2>
          <form onSubmit={handleAddCategory} className="mb-4 flex flex-wrap gap-3">
            <input
              type="text"
              required
              value={newCatName}
              onChange={(e) => setNewCatName(e.target.value)}
              placeholder="New category name"
              className="flex-1 rounded-md border border-gray-300 px-3 py-2 text-sm"
            />
            <input
              type="number"
              min={0}
              max={1000}
              value={newCatSort}
              onChange={(e) => setNewCatSort(e.target.value)}
              className="w-24 rounded-md border border-gray-300 px-3 py-2 text-sm"
              aria-label="Sort order"
            />
            <Button type="submit" variant="primary">
              <Plus className="mr-1 h-4 w-4" /> Add Category
            </Button>
          </form>

          {categories.length === 0 ? (
            <p className="text-sm text-gray-500">No categories yet.</p>
          ) : (
            <ul className="divide-y divide-gray-100">
              {categories.map((cat) => (
                <li key={cat.id} className="flex items-center justify-between py-2.5 text-sm">
                  <span className="font-medium text-gray-900">
                    {cat.name} <span className="text-xs text-gray-400">(order {cat.sortOrder})</span>
                  </span>
                  <button
                    onClick={() => handleDeleteCategory(cat.id)}
                    className="text-red-600 hover:text-red-700"
                    aria-label={`Delete category ${cat.name}`}
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                </li>
              ))}
            </ul>
          )}
        </section>

        <section className="rounded-xl border bg-white p-6 shadow-sm">
          <h2 className="mb-4 text-lg font-semibold text-gray-900">Menu Items</h2>
          <form onSubmit={handleAddItem} className="mb-6 grid gap-3 sm:grid-cols-5">
            <input
              type="text"
              required
              value={newItemName}
              onChange={(e) => setNewItemName(e.target.value)}
              placeholder="Item name"
              className="rounded-md border border-gray-300 px-3 py-2 text-sm"
            />
            <input
              type="text"
              value={newItemDesc}
              onChange={(e) => setNewItemDesc(e.target.value)}
              placeholder="Description"
              className="rounded-md border border-gray-300 px-3 py-2 text-sm"
            />
            <input
              type="number"
              step="0.01"
              min="0.01"
              required
              value={newItemPriceRupees}
              onChange={(e) => setNewItemPriceRupees(e.target.value)}
              placeholder="Price (₹)"
              className="rounded-md border border-gray-300 px-3 py-2 text-sm"
            />
            <select
              value={newItemCatId}
              onChange={(e) => setNewItemCatId(e.target.value)}
              className="rounded-md border border-gray-300 px-3 py-2 text-sm"
            >
              <option value="">Uncategorized</option>
              {categories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
            <Button type="submit" variant="primary">
              <Plus className="mr-1 h-4 w-4" /> Add Item
            </Button>
          </form>

          {items.length === 0 ? (
            <p className="text-sm text-gray-500">No menu items yet.</p>
          ) : (
            <div className="divide-y divide-gray-100">
              {items.map((item) => (
                <div
                  key={item.id}
                  className="flex flex-col gap-2 py-3 sm:flex-row sm:items-center sm:justify-between"
                >
                  <div>
                    <p className="font-medium text-gray-900">
                      {item.name}{" "}
                      <span className="ml-2 text-sm font-semibold text-orange-600">
                        ₹{(item.priceInCents / 100).toFixed(2)}
                      </span>
                    </p>
                    <p className="text-xs text-gray-500">
                      {item.categoryId ? categoryNameById.get(item.categoryId) || "Category" : "Uncategorized"}
                      {item.description ? ` · ${item.description}` : ""}
                    </p>
                  </div>
                  <div className="flex items-center gap-2">
                    <Button
                      variant="outline"
                      onClick={() => handleToggleAvailability(item)}
                      className="h-8 px-3 text-xs"
                    >
                      {item.isAvailable ? "Available (Hide)" : "Unavailable (Show)"}
                    </Button>
                    <button
                      onClick={() => handleDeleteItem(item.id)}
                      className="rounded p-1.5 text-red-600 hover:bg-red-50"
                      aria-label={`Delete item ${item.name}`}
                    >
                      <Trash2 className="h-4 w-4" />
                    </button>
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
