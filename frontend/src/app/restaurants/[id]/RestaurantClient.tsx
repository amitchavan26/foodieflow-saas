"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  ArrowLeft,
  Clock,
  MapPin,
  Minus,
  Phone,
  Plus,
  ShoppingBag,
  Trash2,
} from "lucide-react";
import { MAX_CART_ITEM_QUANTITY, useCart } from "@/context/CartContext";
import {
  createOrder,
  fetchMe,
  fetchRestaurantDetail,
  type CreateOrderResponse,
  type MenuItemDto,
  type PublicRestaurantDetail,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import {
  formatINR,
  getRestaurantInitials,
  getRestaurantTileGradient,
} from "@/lib/format";
import RazorpayCheckout from "@/components/RazorpayCheckout";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog } from "@/components/ui/dialog";
import { EmptyState } from "@/components/ui/empty-state";
import { ErrorState } from "@/components/ui/error-state";
import { Textarea } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { useToast } from "@/components/ui/toast";

const DAY_NAMES: Record<number, string> = {
  1: "Mon",
  2: "Tue",
  3: "Wed",
  4: "Thu",
  5: "Fri",
  6: "Sat",
  7: "Sun",
};

const MAX_DELIVERY_ADDRESS_LENGTH = 500;

export default function RestaurantClient({ restaurantId }: { restaurantId: string }) {
  const router = useRouter();
  const { showToast } = useToast();
  const {
    restaurantId: cartRestaurantId,
    restaurantName: cartRestaurantName,
    items,
    addItem,
    decrementItem,
    removeItem,
    clearCart,
    totalInCents,
    totalQuantity,
  } = useCart();

  const [restaurant, setRestaurant] = useState<PublicRestaurantDetail | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [userPrefill, setUserPrefill] = useState<{ name?: string; email?: string }>();

  const [pendingSwitchItem, setPendingSwitchItem] = useState<MenuItemDto | null>(null);
  const [paymentDetails, setPaymentDetails] = useState<CreateOrderResponse | null>(null);
  const [deliveryAddress, setDeliveryAddress] = useState("");
  const [addressError, setAddressError] = useState("");
  const [isOrderLoading, setIsOrderLoading] = useState(false);
  const [orderError, setOrderError] = useState<string | null>(null);

  const loadRestaurant = useCallback(async () => {
    setIsLoading(true);
    setLoadError(null);
    try {
      const detail = await fetchRestaurantDetail(restaurantId);
      setRestaurant(detail);
    } catch (err) {
      setLoadError(err instanceof Error ? err.message : "Failed to load restaurant menu");
    } finally {
      setIsLoading(false);
    }
  }, [restaurantId]);

  useEffect(() => {
    let cancelled = false;
    void fetchRestaurantDetail(restaurantId)
      .then((detail) => {
        if (!cancelled) {
          setRestaurant(detail);
          setLoadError(null);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setLoadError(
            err instanceof Error ? err.message : "Failed to load restaurant menu",
          );
        }
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    if (getToken()) {
      void fetchMe()
        .then((me) => {
          if (!cancelled) setUserPrefill({ name: me.fullName, email: me.email });
        })
        .catch(() => {});
    }
    return () => {
      cancelled = true;
    };
  }, [restaurantId]);

  const isSameCartRestaurant = cartRestaurantId === restaurantId;
  const activeCartItems = isSameCartRestaurant ? items : [];
  const activeCartTotal = isSameCartRestaurant ? totalInCents : 0;
  const activeCartCount = isSameCartRestaurant ? totalQuantity : 0;

  const groupedSections = useMemo(() => {
    if (!restaurant) return [];
    const sortedCategories = [...restaurant.categories].sort(
      (a, b) => a.sortOrder - b.sortOrder,
    );
    const knownCategoryIds = new Set(sortedCategories.map((c) => c.id));
    const sections = sortedCategories
      .map((cat) => ({
        id: cat.id,
        title: cat.name,
        items: restaurant.menuItems.filter((item) => item.categoryId === cat.id),
      }))
      .filter((section) => section.items.length > 0);

    const uncategorized = restaurant.menuItems.filter(
      (item) => !item.categoryId || !knownCategoryIds.has(item.categoryId),
    );
    if (uncategorized.length > 0) {
      sections.push({
        id: "uncategorized",
        title: sections.length > 0 ? "More Items" : "Menu",
        items: uncategorized,
      });
    }
    return sections;
  }, [restaurant]);

  const getCartQuantity = (menuItemId: string): number => {
    if (!isSameCartRestaurant) return 0;
    return items.find((i) => i.id === menuItemId)?.quantity ?? 0;
  };

  const handleAddClick = (item: MenuItemDto) => {
    if (!item.isAvailable) return;
    const outcome = addItem(
      { id: item.id, name: item.name, priceInCents: item.priceInCents },
      restaurantId,
      { restaurantName: restaurant?.name },
    );
    if (outcome === "conflict") {
      setPendingSwitchItem(item);
      return;
    }
    if (outcome === "max_quantity") {
      showToast({
        variant: "info",
        title: "Maximum item quantity reached",
        description: `Each item is limited to ${MAX_CART_ITEM_QUANTITY} per order.`,
      });
    }
  };

  const handleConfirmSwitch = () => {
    if (!pendingSwitchItem) return;
    addItem(
      {
        id: pendingSwitchItem.id,
        name: pendingSwitchItem.name,
        priceInCents: pendingSwitchItem.priceInCents,
      },
      restaurantId,
      { restaurantName: restaurant?.name, replace: true },
    );
    setPendingSwitchItem(null);
    setPaymentDetails(null);
    setOrderError(null);
  };

  const handleSubmitOrder = async (event: React.FormEvent) => {
    event.preventDefault();
    setAddressError("");
    setOrderError(null);

    if (!getToken()) {
      router.push("/login");
      return;
    }

    const trimmedAddress = deliveryAddress.trim();
    if (!trimmedAddress) {
      setAddressError("Delivery address is required.");
      return;
    }
    if (trimmedAddress.length > MAX_DELIVERY_ADDRESS_LENGTH) {
      setAddressError(
        `Delivery address must be at most ${MAX_DELIVERY_ADDRESS_LENGTH} characters.`,
      );
      return;
    }
    if (activeCartItems.length === 0) {
      setOrderError("Your cart is empty. Add items from this restaurant first.");
      return;
    }

    setIsOrderLoading(true);
    try {
      const response = await createOrder(restaurantId, {
        deliveryAddress: trimmedAddress,
        items: activeCartItems.map((item) => ({
          menuItemId: item.id,
          quantity: item.quantity,
        })),
      });
      setPaymentDetails(response);
    } catch (err) {
      setOrderError(
        err instanceof Error
          ? err.message
          : "Failed to initialize order. Please try again.",
      );
    } finally {
      setIsOrderLoading(false);
    }
  };

  if (isLoading) {
    return (
      <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">
        <Skeleton className="h-44 w-full rounded-[var(--radius-xl)]" />
        <div className="grid gap-6 md:grid-cols-3">
          <div className="space-y-4 md:col-span-2">
            <Skeleton className="h-28 w-full rounded-[var(--radius-xl)]" />
            <Skeleton className="h-28 w-full rounded-[var(--radius-xl)]" />
          </div>
          <Skeleton className="h-72 w-full rounded-[var(--radius-xl)]" />
        </div>
      </main>
    );
  }

  if (loadError || !restaurant) {
    return (
      <main className="mx-auto max-w-2xl px-4 py-12">
        <ErrorState
          title="Could not load restaurant"
          message={loadError ?? "Restaurant is currently unavailable."}
          onRetry={() => void loadRestaurant()}
          action={
            <Link href="/" className={buttonVariants({ variant: "outline" })}>
              Back to Restaurants
            </Link>
          }
        />
      </main>
    );
  }

  const cartPanel = (
    <Card>
      <CardHeader>
        <div className="flex items-center justify-between">
          <CardTitle className="flex items-center gap-2 text-base">
            <ShoppingBag className="h-5 w-5 text-[var(--accent)]" aria-hidden="true" />
            Your Cart
          </CardTitle>
          {activeCartItems.length > 0 && !paymentDetails && (
            <button
              type="button"
              onClick={clearCart}
              className="inline-flex min-h-[36px] items-center gap-1 rounded-[var(--radius-sm)] px-2 text-xs font-medium text-[var(--muted)] hover:bg-[var(--surface-muted)] hover:text-[var(--foreground)]"
            >
              <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
              Clear
            </button>
          )}
        </div>
      </CardHeader>
      <CardContent className="space-y-4">
        {activeCartItems.length === 0 ? (
          <p className="py-4 text-center text-sm text-[var(--muted)]">
            {cartRestaurantId && !isSameCartRestaurant
              ? `Your cart currently has items from ${cartRestaurantName || "another restaurant"}. Add an item here to switch.`
              : "Add items from the menu to start your order."}
          </p>
        ) : (
          <>
            <ul className="space-y-3">
              {activeCartItems.map((item) => (
                <li
                  key={item.id}
                  className="flex items-center justify-between gap-3 text-sm"
                >
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-medium text-[var(--foreground)]">
                      {item.name}
                    </p>
                    <p className="text-xs text-[var(--muted)]">
                      {formatINR(item.priceInCents)} each
                    </p>
                  </div>
                  <div className="flex items-center gap-1.5">
                    {!paymentDetails && (
                      <div className="flex items-center rounded-[var(--radius-md)] border border-[var(--border)]">
                        <button
                          type="button"
                          onClick={() => decrementItem(item.id)}
                          aria-label={`Decrease ${item.name} quantity`}
                          className="inline-flex h-10 w-10 items-center justify-center text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
                        >
                          <Minus className="h-3.5 w-3.5" aria-hidden="true" />
                        </button>
                        <span className="min-w-[24px] text-center text-xs font-semibold">
                          {item.quantity}
                        </span>
                        <button
                          type="button"
                          onClick={() =>
                            addItem(
                              {
                                id: item.id,
                                name: item.name,
                                priceInCents: item.priceInCents,
                              },
                              restaurantId,
                            )
                          }
                          disabled={item.quantity >= MAX_CART_ITEM_QUANTITY}
                          aria-label={`Increase ${item.name} quantity`}
                          className="inline-flex h-10 w-10 items-center justify-center text-[var(--foreground)] hover:bg-[var(--surface-muted)] disabled:opacity-40"
                        >
                          <Plus className="h-3.5 w-3.5" aria-hidden="true" />
                        </button>
                      </div>
                    )}
                    <span className="min-w-[68px] text-right font-semibold text-[var(--foreground)]">
                      {formatINR(item.priceInCents * item.quantity)}
                    </span>
                    {!paymentDetails && (
                      <button
                        type="button"
                        onClick={() => removeItem(item.id)}
                        aria-label={`Remove ${item.name}`}
                        className="inline-flex h-10 w-10 items-center justify-center rounded-[var(--radius-md)] text-[var(--danger-soft-text)] hover:bg-[var(--danger-soft)]"
                      >
                        <Trash2 className="h-4 w-4" aria-hidden="true" />
                      </button>
                    )}
                  </div>
                </li>
              ))}
            </ul>

            <div className="border-t border-[var(--border-subtle)] pt-3">
              <div className="flex items-center justify-between text-base font-bold text-[var(--foreground)]">
                <span>Total</span>
                <span>{formatINR(activeCartTotal)}</span>
              </div>
              <p className="mt-1 text-xs text-[var(--muted)]">
                Final total is verified by the server at checkout.
              </p>
            </div>
          </>
        )}

        {paymentDetails ? (
          <RazorpayCheckout
            paymentDetails={paymentDetails}
            prefill={userPrefill}
            onSuccess={() => {
              clearCart();
              router.push(`/orders/${paymentDetails.orderId}/track`);
            }}
            onOrderCancelled={() => {
              setPaymentDetails(null);
            }}
          />
        ) : (
          <form onSubmit={handleSubmitOrder} className="space-y-3 border-t border-[var(--border-subtle)] pt-3">
            <Textarea
              label="Delivery address"
              value={deliveryAddress}
              onChange={(e) => setDeliveryAddress(e.target.value)}
              placeholder="Flat/House no, building, street, landmark"
              maxLength={MAX_DELIVERY_ADDRESS_LENGTH}
              error={addressError || undefined}
              disabled={isOrderLoading}
            />

            {orderError && (
              <div
                role="alert"
                className="flex items-start gap-2 rounded-[var(--radius-md)] bg-[var(--danger-soft)] p-3 text-xs font-medium text-[var(--danger-soft-text)]"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{orderError}</span>
              </div>
            )}

            <Button
              type="submit"
              variant="primary"
              isLoading={isOrderLoading}
              className="w-full"
              disabled={activeCartItems.length === 0 || isOrderLoading}
            >
              {isOrderLoading
                ? "Creating order..."
                : `Proceed to payment (${formatINR(activeCartTotal)})`}
            </Button>
          </form>
        )}
      </CardContent>
    </Card>
  );

  return (
    <main className="mx-auto max-w-6xl space-y-6 px-4 py-6 pb-24 sm:px-6 sm:py-8 md:pb-10">
      <div>
        <Link
          href="/"
          className="inline-flex min-h-[44px] items-center gap-1.5 text-sm font-medium text-[var(--muted)] hover:text-[var(--foreground)]"
        >
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          Back to restaurants
        </Link>
      </div>

      <section
        aria-labelledby="restaurant-title"
        className="rounded-[var(--radius-xl)] border border-[var(--border-subtle)] bg-[var(--surface)] p-5 shadow-[var(--shadow-sm)] sm:p-6"
      >
        <div className="flex flex-col gap-5 sm:flex-row sm:items-start">
          <div
            aria-hidden="true"
            className={`flex h-20 w-20 shrink-0 items-center justify-center rounded-[var(--radius-xl)] bg-gradient-to-br text-2xl font-bold text-white ${getRestaurantTileGradient(restaurant.name)}`}
          >
            {getRestaurantInitials(restaurant.name)}
          </div>

          <div className="min-w-0 flex-1 space-y-2">
            <div className="flex flex-wrap items-center gap-2">
              <h1
                id="restaurant-title"
                className="text-2xl font-bold text-[var(--foreground)] sm:text-3xl"
              >
                {restaurant.name}
              </h1>
              {restaurant.cuisine && <Badge variant="accent">{restaurant.cuisine}</Badge>}
            </div>

            {restaurant.description && (
              <p className="text-sm text-[var(--muted)]">{restaurant.description}</p>
            )}

            <div className="flex flex-wrap items-center gap-x-5 gap-y-2 text-xs text-[var(--muted)]">
              <span className="inline-flex items-center gap-1.5">
                <MapPin className="h-4 w-4 shrink-0 text-[var(--accent)]" aria-hidden="true" />
                {restaurant.addressLine}
              </span>
              <span className="inline-flex items-center gap-1.5">
                <Clock className="h-4 w-4 shrink-0" aria-hidden="true" />
                {restaurant.prepTimeMinutes} min prep
              </span>
              {restaurant.phone && (
                <span className="inline-flex items-center gap-1.5">
                  <Phone className="h-4 w-4 shrink-0" aria-hidden="true" />
                  {restaurant.phone}
                </span>
              )}
            </div>

            <div className="pt-2">
              <p className="text-xs font-semibold text-[var(--foreground)]">
                Opening hours (informational)
              </p>
              {restaurant.openingHours.length > 0 ? (
                <div className="mt-1.5 flex flex-wrap gap-2">
                  {restaurant.openingHours.map((slot) => (
                    <span
                      key={slot.dayOfWeek}
                      className="rounded-[var(--radius-sm)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] px-2.5 py-1 text-xs text-[var(--muted)]"
                    >
                      <span className="font-semibold text-[var(--foreground)]">
                        {DAY_NAMES[slot.dayOfWeek] ?? `Day ${slot.dayOfWeek}`}:
                      </span>{" "}
                      {slot.closed ? "Closed" : `${slot.openTime}–${slot.closeTime}`}
                    </span>
                  ))}
                </div>
              ) : (
                <p className="mt-1 text-xs text-[var(--muted)]">
                  Opening hours not listed by this restaurant.
                </p>
              )}
              <p className="mt-1 text-[11px] text-[var(--muted)]">
                Hours shown above are informational and do not restrict placing orders.
              </p>
            </div>
          </div>
        </div>
      </section>

      <div className="grid gap-6 md:grid-cols-3 md:items-start">
        <div className="space-y-6 md:col-span-2">
          {groupedSections.length === 0 ? (
            <EmptyState
              title="Menu is empty"
              description="This restaurant has not published any menu items yet."
            />
          ) : (
            groupedSections.map((section) => (
              <section key={section.id} aria-labelledby={`cat-${section.id}`} className="space-y-3">
                <h2
                  id={`cat-${section.id}`}
                  className="text-lg font-bold text-[var(--foreground)]"
                >
                  {section.title}
                </h2>
                <div className="space-y-3">
                  {section.items.map((item) => {
                    const qty = getCartQuantity(item.id);
                    return (
                      <Card key={item.id}>
                        <CardContent className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
                          <div className="min-w-0 flex-1 space-y-1">
                            <div className="flex flex-wrap items-center gap-2">
                              <h3 className="font-semibold text-[var(--foreground)]">
                                {item.name}
                              </h3>
                              {!item.isAvailable && (
                                <Badge variant="neutral">Unavailable</Badge>
                              )}
                            </div>
                            {item.description && (
                              <p className="text-sm text-[var(--muted)]">{item.description}</p>
                            )}
                            <p className="text-sm font-semibold text-[var(--accent-soft-text)]">
                              {formatINR(item.priceInCents)}
                            </p>
                          </div>

                          <div className="shrink-0">
                            {qty > 0 ? (
                              <div className="inline-flex items-center rounded-[var(--radius-md)] border border-[var(--border)] bg-[var(--surface)]">
                                <button
                                  type="button"
                                  onClick={() => decrementItem(item.id)}
                                  aria-label={`Remove one ${item.name}`}
                                  className="inline-flex h-11 w-11 items-center justify-center text-[var(--foreground)] hover:bg-[var(--surface-muted)]"
                                >
                                  <Minus className="h-4 w-4" aria-hidden="true" />
                                </button>
                                <span
                                  data-testid={`qty-${item.id}`}
                                  className="min-w-[28px] text-center text-sm font-semibold"
                                >
                                  {qty}
                                </span>
                                <button
                                  type="button"
                                  onClick={() => handleAddClick(item)}
                                  disabled={qty >= MAX_CART_ITEM_QUANTITY}
                                  aria-label={`Add one more ${item.name}`}
                                  className="inline-flex h-11 w-11 items-center justify-center text-[var(--foreground)] hover:bg-[var(--surface-muted)] disabled:opacity-40"
                                >
                                  <Plus className="h-4 w-4" aria-hidden="true" />
                                </button>
                              </div>
                            ) : (
                              <Button
                                variant="outline"
                                disabled={!item.isAvailable}
                                onClick={() => handleAddClick(item)}
                                className="w-full sm:w-auto"
                              >
                                {item.isAvailable ? "Add" : "Unavailable"}
                              </Button>
                            )}
                          </div>
                        </CardContent>
                      </Card>
                    );
                  })}
                </div>
              </section>
            ))
          )}
        </div>

        <aside id="cart-checkout" aria-label="Order cart and checkout" className="md:sticky md:top-20">
          {cartPanel}
        </aside>
      </div>

      {activeCartCount > 0 && (
        <div className="fixed inset-x-0 bottom-0 z-30 border-t border-[var(--border)] bg-[var(--surface)] p-3 shadow-[var(--shadow-md)] md:hidden">
          <Button
            variant="primary"
            className="w-full justify-between"
            onClick={() => {
              document.getElementById("cart-checkout")?.scrollIntoView({ behavior: "smooth" });
            }}
          >
            <span>
              {activeCartCount} {activeCartCount === 1 ? "item" : "items"} · View Cart
            </span>
            <span>{formatINR(activeCartTotal)}</span>
          </Button>
        </div>
      )}

      <Dialog
        open={Boolean(pendingSwitchItem)}
        onClose={() => setPendingSwitchItem(null)}
        title="Start a new cart?"
        description={`Your cart currently contains items from ${cartRestaurantName || "another restaurant"}. Replacing it will clear those items.`}
      >
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button variant="outline" onClick={() => setPendingSwitchItem(null)}>
            Keep current cart
          </Button>
          <Button variant="primary" onClick={handleConfirmSwitch}>
            Replace cart
          </Button>
        </div>
      </Dialog>
    </main>
  );
}
