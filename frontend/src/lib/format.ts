import { useSyncExternalStore } from "react";

const inrFormatter = new Intl.NumberFormat("en-IN", {
  style: "currency",
  currency: "INR",
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

export const MAX_MENU_ITEM_PRICE_PAISE = 500_000;

export function parseRupeesToPaise(
  raw: string,
  maxPaise: number = MAX_MENU_ITEM_PRICE_PAISE,
): { paise: number; error?: undefined } | { paise?: undefined; error: string } {
  const trimmed = raw.trim();
  if (!trimmed) {
    return { error: "Price is required." };
  }
  if (!/^\d+(\.\d+)?$/.test(trimmed)) {
    return { error: "Enter a valid non-negative price (up to 2 decimal places)." };
  }
  const [wholePart, fracPart = ""] = trimmed.split(".");
  if (fracPart.length > 2) {
    return { error: "Price supports up to 2 decimal places." };
  }
  const whole = Number(wholePart);
  const frac = Number(fracPart.padEnd(2, "0"));
  const paise = whole * 100 + frac;
  if (!Number.isSafeInteger(paise) || paise <= 0) {
    return { error: "Price must be greater than ₹0.00." };
  }
  if (paise > maxPaise) {
    return { error: `Price cannot exceed ${formatINR(maxPaise)}.` };
  }
  return { paise };
}

export function formatINR(paise: number): string {
  const safe = Number.isFinite(paise) ? paise : 0;
  return inrFormatter.format(safe / 100);
}

export function formatDistanceMeters(meters: number | null | undefined): string | null {
  if (meters == null || !Number.isFinite(meters) || meters < 0) {
    return null;
  }
  if (meters < 1000) {
    return `${Math.round(meters)} m`;
  }
  return `${(meters / 1000).toFixed(1)} km`;
}

export function getDefaultCoordinates(): { lat: number; lng: number } {
  const rawLat = process.env.NEXT_PUBLIC_DEFAULT_LAT;
  const rawLng = process.env.NEXT_PUBLIC_DEFAULT_LNG;
  const lat = rawLat !== undefined && rawLat.trim() !== "" ? Number(rawLat) : 18.5204;
  const lng = rawLng !== undefined && rawLng.trim() !== "" ? Number(rawLng) : 73.8567;
  return {
    lat: Number.isFinite(lat) && lat >= -90 && lat <= 90 ? lat : 18.5204,
    lng: Number.isFinite(lng) && lng >= -180 && lng <= 180 ? lng : 73.8567,
  };
}

export function getRestaurantInitials(name: string): string {
  const words = name
    .trim()
    .split(/\s+/)
    .filter((w) => /[A-Za-z0-9]/.test(w));
  if (words.length === 0) return "FF";
  if (words.length === 1) {
    return words[0].replace(/[^A-Za-z0-9]/g, "").slice(0, 2).toUpperCase() || "FF";
  }
  const first = words[0].replace(/[^A-Za-z0-9]/g, "")[0] ?? "";
  const second = words[1].replace(/[^A-Za-z0-9]/g, "")[0] ?? "";
  return `${first}${second}`.toUpperCase() || "FF";
}

const TILE_GRADIENTS = [
  "from-orange-700 to-amber-700",
  "from-rose-700 to-orange-700",
  "from-emerald-700 to-teal-800",
  "from-indigo-700 to-blue-800",
  "from-amber-800 to-stone-800",
  "from-purple-700 to-fuchsia-800",
];

export function getRestaurantTileGradient(name: string): string {
  let hash = 0;
  for (let i = 0; i < name.length; i += 1) {
    hash = (hash * 31 + name.charCodeAt(i)) >>> 0;
  }
  return TILE_GRADIENTS[hash % TILE_GRADIENTS.length];
}

const emptySubscribe = () => () => {};

/**
 * Hydration-safe mounted flag: always false on the server and during the initial
 * client hydration pass, flipping to true immediately after mount.
 */
export function useIsMounted(): boolean {
  return useSyncExternalStore(
    emptySubscribe,
    () => true,
    () => false,
  );
}

export function formatUtcTimestamp(iso: string | null | undefined): string {
  if (!iso) return "";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toISOString().replace("T", " ").slice(0, 16) + " UTC";
}

export function formatLocalDateTime(
  iso: string | null | undefined,
  mounted: boolean,
): string {
  if (!iso) return "";
  if (!mounted) {
    return formatUtcTimestamp(iso);
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("en-IN", {
    day: "numeric",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}
