"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { Clock, Compass, LocateFixed, MapPin, Search, SlidersHorizontal } from "lucide-react";
import { fetchRestaurants, type RestaurantSummary } from "@/lib/api";
import {
  formatDistanceMeters,
  getDefaultCoordinates,
  getRestaurantInitials,
  getRestaurantTileGradient,
} from "@/lib/format";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { EmptyState } from "@/components/ui/empty-state";
import { ErrorState } from "@/components/ui/error-state";
import { Input } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { RestaurantCardSkeleton } from "@/components/ui/skeleton";

type LocationMode = "default" | "gps" | "custom" | "all";

const RADIUS_OPTIONS = [
  { value: "2000", label: "Within 2 km" },
  { value: "5000", label: "Within 5 km" },
  { value: "10000", label: "Within 10 km" },
  { value: "25000", label: "Within 25 km" },
];

export default function Home() {
  const defaultCoords = getDefaultCoordinates();

  const [locationMode, setLocationMode] = useState<LocationMode>("default");
  const [coords, setCoords] = useState<{ lat: number; lng: number }>(defaultCoords);
  const [showManualCoords, setShowManualCoords] = useState(false);
  const [manualLat, setManualLat] = useState(String(defaultCoords.lat));
  const [manualLng, setManualLng] = useState(String(defaultCoords.lng));
  const [coordError, setCoordError] = useState<string | null>(null);
  const [locationNotice, setLocationNotice] = useState<string | null>(null);
  const [locating, setLocating] = useState(false);

  const [radiusMeters, setRadiusMeters] = useState(10000);
  const [searchInput, setSearchInput] = useState("");
  const [cuisineInput, setCuisineInput] = useState("");
  const [appliedQ, setAppliedQ] = useState("");
  const [appliedCuisine, setAppliedCuisine] = useState("");

  const [restaurants, setRestaurants] = useState<RestaurantSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadRestaurants = useCallback(async () => {
    setIsLoading(true);
    setError(null);
    try {
      const data = await fetchRestaurants(
        locationMode === "all"
          ? { q: appliedQ, cuisine: appliedCuisine }
          : {
              lat: coords.lat,
              lng: coords.lng,
              radiusMeters,
              q: appliedQ,
              cuisine: appliedCuisine,
            },
      );
      setRestaurants(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load restaurants");
    } finally {
      setIsLoading(false);
    }
  }, [locationMode, coords.lat, coords.lng, radiusMeters, appliedQ, appliedCuisine]);

  useEffect(() => {
    let cancelled = false;
    void fetchRestaurants(
      locationMode === "all"
        ? { q: appliedQ, cuisine: appliedCuisine }
        : {
            lat: coords.lat,
            lng: coords.lng,
            radiusMeters,
            q: appliedQ,
            cuisine: appliedCuisine,
          },
    )
      .then((data) => {
        if (!cancelled) {
          setRestaurants(data);
          setError(null);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load restaurants");
        }
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [locationMode, coords.lat, coords.lng, radiusMeters, appliedQ, appliedCuisine]);

  const handleUseMyLocation = () => {
    if (typeof navigator === "undefined" || !navigator.geolocation) {
      setLocationNotice("Geolocation is unavailable in this browser. Showing default city or enter coordinates.");
      return;
    }
    setLocating(true);
    setLocationNotice(null);
    setCoordError(null);
    navigator.geolocation.getCurrentPosition(
      (position) => {
        const nextLat = Number(position.coords.latitude.toFixed(6));
        const nextLng = Number(position.coords.longitude.toFixed(6));
        setCoords({ lat: nextLat, lng: nextLng });
        setManualLat(String(nextLat));
        setManualLng(String(nextLng));
        setLocationMode("gps");
        setShowManualCoords(false);
        setLocating(false);
      },
      () => {
        setLocationNotice(
          "Location permission was denied or unavailable. Using default city coordinates or enter yours manually.",
        );
        setLocating(false);
      },
      { enableHighAccuracy: false, timeout: 8000 },
    );
  };

  const handleUseDefaultCity = () => {
    const def = getDefaultCoordinates();
    setCoords(def);
    setManualLat(String(def.lat));
    setManualLng(String(def.lng));
    setCoordError(null);
    setLocationNotice(null);
    setLocationMode("default");
    setShowManualCoords(false);
  };

  const handleApplyManualCoords = (event: React.FormEvent) => {
    event.preventDefault();
    const lat = Number(manualLat.trim());
    const lng = Number(manualLng.trim());
    if (!Number.isFinite(lat) || lat < -90 || lat > 90) {
      setCoordError("Latitude must be between -90 and 90.");
      return;
    }
    if (!Number.isFinite(lng) || lng < -180 || lng > 180) {
      setCoordError("Longitude must be between -180 and 180.");
      return;
    }
    setCoordError(null);
    setLocationNotice(null);
    setCoords({ lat, lng });
    setLocationMode("custom");
  };

  const handleSearchSubmit = (event: React.FormEvent) => {
    event.preventDefault();
    setAppliedQ(searchInput.trim());
    setAppliedCuisine(cuisineInput.trim());
  };

  const handleShowAllRestaurants = () => {
    setLocationMode("all");
    setLocationNotice(null);
    setCoordError(null);
  };

  const handleResetFilters = () => {
    setSearchInput("");
    setCuisineInput("");
    setAppliedQ("");
    setAppliedCuisine("");
  };

  const trimmedInput = searchInput.trim();
  const shortQueryWarning = trimmedInput.length === 1;

  return (
    <main className="mx-auto max-w-6xl space-y-6 px-4 py-6 sm:px-6 sm:py-8">
      <section
        aria-labelledby="home-heading"
        className="rounded-[var(--radius-xl)] border border-[var(--border-subtle)] bg-[var(--surface)] p-5 shadow-[var(--shadow-sm)] sm:p-6"
      >
        <div className="flex flex-col justify-between gap-4 lg:flex-row lg:items-start">
          <div>
            <p className="text-xs font-semibold tracking-wider text-[var(--accent-soft-text)] uppercase">
              Fresh food near you
            </p>
            <h1
              id="home-heading"
              className="mt-1 text-2xl font-bold tracking-tight text-[var(--foreground)] sm:text-3xl"
            >
              Order from local kitchens
            </h1>
            <p className="mt-1 flex flex-wrap items-center gap-1.5 text-sm text-[var(--muted)]">
              <MapPin className="h-4 w-4 shrink-0 text-[var(--accent)]" aria-hidden="true" />
              {locationMode === "all" ? (
                <span>Showing all active restaurants regardless of distance.</span>
              ) : locationMode === "gps" ? (
                <span>
                  Searching near your location ({coords.lat.toFixed(4)}, {coords.lng.toFixed(4)}).
                </span>
              ) : locationMode === "custom" ? (
                <span>
                  Searching near custom coordinates ({coords.lat.toFixed(4)},{" "}
                  {coords.lng.toFixed(4)}).
                </span>
              ) : (
                <span>
                  Searching near default city ({coords.lat.toFixed(4)}, {coords.lng.toFixed(4)}).
                </span>
              )}
            </p>
          </div>

          <div className="flex flex-wrap gap-2">
            <Button
              variant="primary"
              onClick={handleUseMyLocation}
              isLoading={locating}
            >
              <LocateFixed className="h-4 w-4" aria-hidden="true" />
              Use my location
            </Button>
            {locationMode !== "default" && (
              <Button variant="outline" onClick={handleUseDefaultCity}>
                Use default city
              </Button>
            )}
            <Button
              variant="outline"
              aria-expanded={showManualCoords}
              onClick={() => setShowManualCoords((prev) => !prev)}
            >
              <SlidersHorizontal className="h-4 w-4" aria-hidden="true" />
              Coordinates
            </Button>
            {locationMode !== "all" && (
              <Button variant="ghost" onClick={handleShowAllRestaurants}>
                <Compass className="h-4 w-4" aria-hidden="true" />
                Show all
              </Button>
            )}
          </div>
        </div>

        {locationNotice && (
          <p
            role="status"
            className="mt-3 rounded-[var(--radius-md)] bg-[var(--warning-soft)] px-3 py-2 text-xs font-medium text-[var(--warning-soft-text)]"
          >
            {locationNotice}
          </p>
        )}

        {showManualCoords && (
          <form
            onSubmit={handleApplyManualCoords}
            className="mt-4 grid gap-3 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] p-4 sm:grid-cols-3 sm:items-end"
          >
            <Input
              label="Latitude"
              type="number"
              step="any"
              value={manualLat}
              onChange={(e) => setManualLat(e.target.value)}
              required
            />
            <Input
              label="Longitude"
              type="number"
              step="any"
              value={manualLng}
              onChange={(e) => setManualLng(e.target.value)}
              required
            />
            <Button type="submit" variant="primary" className="w-full">
              Apply location
            </Button>
            {coordError && (
              <p
                role="alert"
                className="text-xs font-medium text-[var(--danger-soft-text)] sm:col-span-3"
              >
                {coordError}
              </p>
            )}
          </form>
        )}

        <form
          onSubmit={handleSearchSubmit}
          className="mt-5 grid gap-3 border-t border-[var(--border-subtle)] pt-5 sm:grid-cols-2 lg:grid-cols-12 lg:items-end"
        >
          <div className="sm:col-span-2 lg:col-span-5">
            <Input
              label="Search restaurants"
              type="search"
              placeholder="Restaurant name (min 2 characters)"
              value={searchInput}
              onChange={(e) => {
                const value = e.target.value;
                setSearchInput(value);
                if (value.trim() === "") {
                  setAppliedQ("");
                }
              }}
              error={
                shortQueryWarning
                  ? "Enter at least 2 characters to search by name."
                  : undefined
              }
            />
          </div>

          <div className="lg:col-span-3">
            <Input
              label="Cuisine"
              placeholder="All cuisines (e.g. Italian)"
              value={cuisineInput}
              onChange={(e) => {
                const value = e.target.value;
                setCuisineInput(value);
                if (value.trim() === "") {
                  setAppliedCuisine("");
                }
              }}
            />
          </div>

          <div className="lg:col-span-2">
            <Select
              label="Radius"
              value={String(radiusMeters)}
              disabled={locationMode === "all"}
              onChange={(e) => setRadiusMeters(Number(e.target.value))}
            >
              {RADIUS_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </Select>
          </div>

          <div className="flex gap-2 sm:col-span-2 lg:col-span-2">
            <Button
              type="submit"
              variant="primary"
              className="flex-1 whitespace-nowrap"
              disabled={shortQueryWarning}
            >
              <Search className="h-4 w-4" aria-hidden="true" />
              Search
            </Button>
          </div>
        </form>
      </section>

      {isLoading ? (
        <section aria-label="Loading restaurants" className="grid gap-4 md:grid-cols-2">
          <RestaurantCardSkeleton />
          <RestaurantCardSkeleton />
          <RestaurantCardSkeleton />
          <RestaurantCardSkeleton />
        </section>
      ) : error ? (
        <ErrorState
          title="Failed to load restaurants"
          message={error}
          onRetry={() => void loadRestaurants()}
        />
      ) : restaurants.length === 0 ? (
        <EmptyState
          icon={<MapPin className="h-6 w-6" aria-hidden="true" />}
          title="No restaurants found"
          description={
            locationMode === "all"
              ? "No restaurants matched your current search or cuisine filter."
              : "No open restaurants matched within this radius. You can view all active restaurants across the city."
          }
          action={
            <>
              {locationMode !== "all" && (
                <Button variant="primary" onClick={handleShowAllRestaurants}>
                  Show all restaurants
                </Button>
              )}
              {(appliedQ || appliedCuisine) && (
                <Button variant="outline" onClick={handleResetFilters}>
                  Clear search filters
                </Button>
              )}
            </>
          }
        />
      ) : (
        <section aria-label="Restaurant results" className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2 text-sm text-[var(--muted)]">
            <span>
              {restaurants.length}{" "}
              {restaurants.length === 1 ? "restaurant" : "restaurants"} available
            </span>
            {(appliedQ || appliedCuisine) && (
              <button
                type="button"
                onClick={handleResetFilters}
                className="font-medium text-[var(--accent-soft-text)] hover:underline"
              >
                Reset search filters
              </button>
            )}
          </div>

          <div className="grid gap-4 lg:grid-cols-2">
            {restaurants.map((restaurant) => {
              const distanceLabel = formatDistanceMeters(restaurant.distanceMeters);
              return (
                <Card
                  key={restaurant.id}
                  className="transition-shadow hover:shadow-[var(--shadow-md)]"
                >
                  <CardContent className="flex flex-col gap-4 sm:flex-row sm:items-center">
                    <div
                      aria-hidden="true"
                      className={`flex h-16 w-16 shrink-0 items-center justify-center rounded-[var(--radius-lg)] bg-gradient-to-br text-lg font-bold text-white ${getRestaurantTileGradient(restaurant.name)}`}
                    >
                      {getRestaurantInitials(restaurant.name)}
                    </div>

                    <div className="min-w-0 flex-1 space-y-1.5">
                      <div className="flex flex-wrap items-center gap-2">
                        <h2 className="truncate text-lg font-semibold text-[var(--foreground)]">
                          {restaurant.name}
                        </h2>
                        {restaurant.cuisine && (
                          <Badge variant="accent">{restaurant.cuisine}</Badge>
                        )}
                      </div>

                      <p className="flex items-start gap-1.5 text-sm text-[var(--muted)]">
                        <MapPin className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                        <span className="line-clamp-1">{restaurant.addressLine}</span>
                      </p>

                      <div className="flex flex-wrap items-center gap-3 text-xs text-[var(--muted)]">
                        <span className="inline-flex items-center gap-1">
                          <Clock className="h-3.5 w-3.5" aria-hidden="true" />
                          {restaurant.prepTimeMinutes ?? 25} min prep
                        </span>
                        {distanceLabel && (
                          <span className="font-medium text-[var(--foreground)]">
                            {distanceLabel} away
                          </span>
                        )}
                      </div>
                    </div>

                    <Link
                      href={`/restaurants/${restaurant.id}`}
                      className="inline-flex min-h-[44px] w-full shrink-0 items-center justify-center rounded-[var(--radius-md)] border border-[var(--border)] bg-[var(--surface)] px-4 text-sm font-medium text-[var(--foreground)] transition-colors hover:bg-[var(--surface-muted)] sm:w-auto"
                    >
                      View menu
                    </Link>
                  </CardContent>
                </Card>
              );
            })}
          </div>
        </section>
      )}
    </main>
  );
}
