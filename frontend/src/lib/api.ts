import { getToken, removeToken, setToken } from "@/lib/auth";
import { emitToast } from "@/lib/toastEvents";

export class ApiError extends Error {
  readonly status: number;
  readonly details?: Record<string, string>;

  constructor(message: string, status: number, details?: Record<string, string>) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.details = details;
  }
}

export function resolveApiBaseUrl(
  url: string | undefined = process.env.NEXT_PUBLIC_API_URL,
  nodeEnv: string | undefined = process.env.NODE_ENV,
): string {
  if (!url || url.trim() === "") {
    if (nodeEnv === "production") {
      throw new Error(
        "FATAL: NEXT_PUBLIC_API_URL environment variable is missing in production.",
      );
    }
    return "http://localhost:8081/api/v1";
  }
  return url.trim().replace(/\/$/, "");
}

const API_BASE_URL = resolveApiBaseUrl();

export type CreateOrderPayload = {
  deliveryAddress: string;
  items: { menuItemId: string; quantity: number }[];
};

export type CreateOrderResponse = {
  orderId: string;
  razorpayOrderId: string;
  amount: number;
  currency: string;
  keyId: string;
  name: string;
  description: string;
};

export type OrderHistoryItem = {
  name: string;
  quantity: number;
  priceInCents: number;
};

export type OrderHistory = {
  id: string;
  status: string;
  totalInCents: number;
  deliveryAddress: string;
  createdAt: string;
  items: OrderHistoryItem[];
  rejectionReason?: string | null;
  paidAt?: string | null;
  acceptedAt?: string | null;
  preparingAt?: string | null;
  readyAt?: string | null;
  cancelledAt?: string | null;
};

export type OwnerOrder = {
  id: string;
  restaurantId: string;
  status: string;
  customerFirstName: string;
  deliveryAddress: string;
  totalAmountInCents: number;
  rejectionReason: string | null;
  createdAt: string;
  paidAt: string | null;
  acceptedAt: string | null;
  preparingAt: string | null;
  readyAt: string | null;
  cancelledAt: string | null;
  items: OrderHistoryItem[];
  driverAssigned?: boolean;
  driverFirstName?: string | null;
  deliveryStatus?: string | null;
};

export type DriverProfile = {
  id: string;
  userId: string;
  vehicleType: string;
  licenseNumber: string;
  status: string;
  hasLocation: boolean;
  latitude: number | null;
  longitude: number | null;
  lastLocationAt: string | null;
  availableSince: string | null;
};

export type OnboardDriverPayload = {
  vehicleType: string;
  licenseNumber: string;
};

export type DriverOrder = {
  orderId: string;
  deliveryStatus: string;
  orderStatus: string | null;
  restaurantName: string;
  restaurantAddress: string;
  customerFirstName: string;
  deliveryAddress: string;
  totalAmountInCents: number;
  assignedAt: string;
  pickedUpAt: string | null;
  deliveredAt: string | null;
};

export type PaginatedDriverOrdersResponse = {
  content: DriverOrder[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  empty: boolean;
};

export type CustomerDeliveryInfo = {
  orderId: string;
  orderStatus: string;
  assigned: boolean;
  driverFirstName: string | null;
  vehicleType: string | null;
  deliveryStatus: string | null;
  coarseLatitude: number | null;
  coarseLongitude: number | null;
  assignedAt: string | null;
  pickedUpAt: string | null;
  deliveredAt: string | null;
};

export type PaginatedOwnerOrdersResponse = {
  content: OwnerOrder[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  empty: boolean;
};

export type PaginatedOrdersResponse = {
  content: OrderHistory[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  empty: boolean;
};

export type UserMeResponse = {
  id: string;
  email: string;
  fullName: string;
  role: string;
  status: string;
};

export type OpeningHour = {
  dayOfWeek: number;
  openTime: string | null;
  closeTime: string | null;
  closed: boolean;
};

export type OwnerRestaurant = {
  id: string;
  ownerUserId: string;
  name: string;
  slug: string;
  description: string | null;
  cuisine: string | null;
  phone: string;
  addressLine: string;
  latitude: number;
  longitude: number;
  status: string;
  paused: boolean;
  rejectionReason?: string | null;
  suspensionReason?: string | null;
  prepTimeMinutes: number;
  deliveryRadiusMeters: number;
  openingHours: OpeningHour[];
};

export type OnboardRestaurantPayload = {
  name: string;
  description?: string;
  cuisine: string;
  phone: string;
  addressLine: string;
  latitude: number;
  longitude: number;
  prepTimeMinutes: number;
  deliveryRadiusMeters: number;
  openingHours?: OpeningHour[];
};

export type UpdateRestaurantPayload = Partial<OnboardRestaurantPayload>;

export type MenuCategory = {
  id: string;
  name: string;
  sortOrder: number;
};

export type MenuItemDto = {
  id: string;
  categoryId: string | null;
  name: string;
  description: string | null;
  priceInCents: number;
  isAvailable: boolean;
};

export type CreateMenuItemPayload = {
  name: string;
  description?: string;
  priceInCents: number;
  categoryId?: string | null;
  isAvailable?: boolean;
};

export type UpdateMenuItemPayload = {
  name?: string;
  description?: string;
  priceInCents?: number;
  categoryId?: string | null;
  clearCategory?: boolean;
  isAvailable?: boolean;
};

function getHeaders(): HeadersInit {
  const headers: HeadersInit = {
    "Content-Type": "application/json",
  };
  const token = getToken();
  if (token) {
    headers["Authorization"] = `Bearer ${token}`;
  }
  return headers;
}

async function readErrorPayload(
  response: Response,
  fallback: string,
): Promise<{ message: string; details?: Record<string, string> }> {
  const errorData = await response.json().catch(() => ({}));
  const typed = errorData as { message?: string; details?: Record<string, string> };
  if (typed.details && typeof typed.details === "object") {
    const cleanDetails: Record<string, string> = {};
    for (const [k, v] of Object.entries(typed.details)) {
      if (typeof v === "string" && v.trim() !== "") {
        cleanDetails[k] = v;
      }
    }
    const firstMsg = Object.values(cleanDetails)[0];
    if (firstMsg) {
      return { message: firstMsg, details: cleanDetails };
    }
  }
  return { message: typed.message || fallback };
}

async function readError(response: Response, fallback: string) {
  const { message } = await readErrorPayload(response, fallback);
  return message;
}

function handleUnauthorized(): never {
  removeToken();
  emitToast({
    variant: "error",
    title: "Session expired",
    description: "Please sign in again to continue.",
  });
  if (typeof window !== "undefined") {
    window.dispatchEvent(new Event("auth-change"));
    if (!window.location.pathname.startsWith("/login")) {
      window.location.replace("/login");
    }
  }
  throw new ApiError("Unauthorized", 401);
}

export function isUnauthorizedError(
  err: unknown,
  redirect?: { push: (path: string) => void } | ((path: string) => void),
): boolean {
  if (err instanceof ApiError && err.status === 401) {
    removeToken();
    if (typeof redirect === "function") {
      redirect("/login");
    } else {
      redirect?.push("/login");
    }
    return true;
  }
  return false;
}

async function requestJson<T>(
  path: string,
  options: RequestInit = {},
  fallbackError: string = "Request failed",
): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    headers: {
      ...getHeaders(),
      ...(options.headers || {}),
    },
    cache: "no-store",
  });

  if (response.status === 401) {
    handleUnauthorized();
  }
  if (!response.ok) {
    const { message, details } = await readErrorPayload(response, fallbackError);
    if (response.status === 403) {
      emitToast({
        variant: "error",
        title: "Access denied",
        description: message,
      });
    }
    throw new ApiError(message, response.status, details);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return response.json() as Promise<T>;
}

export type RestaurantSummary = {
  id: string;
  name: string;
  addressLine: string;
  status?: string;
  prepTimeMinutes?: number;
  cuisine?: string | null;
  description?: string | null;
  latitude?: number | null;
  longitude?: number | null;
  deliveryRadiusMeters?: number | null;
  distanceMeters?: number | null;
};

export type RestaurantSearchParams = {
  lat?: number;
  lng?: number;
  radiusMeters?: number;
  q?: string;
  cuisine?: string;
};

export type PublicRestaurantDetail = {
  id: string;
  name: string;
  slug: string;
  description: string | null;
  cuisine: string | null;
  phone: string;
  addressLine: string;
  latitude: number | null;
  longitude: number | null;
  status: string;
  prepTimeMinutes: number;
  deliveryRadiusMeters: number;
  openingHours: OpeningHour[];
  categories: MenuCategory[];
  menuItems: MenuItemDto[];
};

export async function fetchRestaurants(
  latOrOptions?: number | RestaurantSearchParams,
  lng?: number,
  radiusMeters: number = 5000,
): Promise<RestaurantSummary[]> {
  const opts: RestaurantSearchParams =
    typeof latOrOptions === "object" && latOrOptions !== null
      ? latOrOptions
      : { lat: latOrOptions, lng, radiusMeters };

  const params = new URLSearchParams();
  if (opts.lat !== undefined && opts.lng !== undefined) {
    params.append("lat", opts.lat.toString());
    params.append("lng", opts.lng.toString());
    params.append("radiusMeters", (opts.radiusMeters ?? 5000).toString());
  }
  const trimmedQ = opts.q?.trim();
  if (trimmedQ && trimmedQ.length >= 2) {
    params.append("q", trimmedQ);
  }
  const trimmedCuisine = opts.cuisine?.trim();
  if (trimmedCuisine) {
    params.append("cuisine", trimmedCuisine);
  }
  const query = params.toString();
  return requestJson<RestaurantSummary[]>(
    query ? `/restaurants?${query}` : "/restaurants",
    {},
    "Failed to fetch restaurants",
  );
}

export async function fetchRestaurantDetail(
  restaurantId: string,
): Promise<PublicRestaurantDetail> {
  return requestJson<PublicRestaurantDetail>(
    `/restaurants/${restaurantId}`,
    {},
    "Failed to load restaurant",
  );
}

export async function fetchMenuItems(restaurantId: string): Promise<MenuItemDto[]> {
  return requestJson<MenuItemDto[]>(
    `/restaurants/${restaurantId}/menu-items`,
    {},
    "Failed to fetch menu items",
  );
}

export async function createOrder(
  restaurantId: string,
  payload: CreateOrderPayload,
): Promise<CreateOrderResponse> {
  return requestJson<CreateOrderResponse>(
    `/restaurants/${restaurantId}/orders`,
    {
      method: "POST",
      body: JSON.stringify(payload),
    },
    "Failed to create order",
  );
}

export type VerifyPaymentPayload = {
  razorpayPaymentId: string;
  razorpaySignature: string;
};

export async function verifyOrderPayment(
  orderId: string,
  payload: VerifyPaymentPayload,
): Promise<OrderHistory> {
  return requestJson<OrderHistory>(
    `/orders/${orderId}/verify-payment`,
    {
      method: "POST",
      body: JSON.stringify(payload),
    },
    "Payment verification failed",
  );
}

export async function fetchMyOrders(
  page: number = 0,
  size: number = 20,
): Promise<PaginatedOrdersResponse> {
  const params = new URLSearchParams({
    page: page.toString(),
    size: size.toString(),
  });
  return requestJson<PaginatedOrdersResponse>(
    `/orders/my-orders?${params.toString()}`,
    {},
    "Failed to fetch orders",
  );
}

export async function fetchOrder(orderId: string): Promise<OrderHistory> {
  return requestJson<OrderHistory>(
    `/orders/${orderId}`,
    {},
    "Failed to fetch order",
  );
}

export async function cancelMyOrder(
  orderId: string,
  reason?: string,
): Promise<OrderHistory> {
  return requestJson<OrderHistory>(
    `/orders/${orderId}/cancel`,
    {
      method: "POST",
      body: JSON.stringify(reason ? { reason } : {}),
    },
    "Failed to cancel order",
  );
}

export async function fetchOwnerOrders(
  restaurantId: string,
  status?: string,
  page: number = 0,
  size: number = 20,
): Promise<PaginatedOwnerOrdersResponse> {
  const params = new URLSearchParams({
    page: page.toString(),
    size: size.toString(),
  });
  if (status && status.trim() !== "") {
    params.set("status", status.trim());
  }
  return requestJson<PaginatedOwnerOrdersResponse>(
    `/owner/restaurants/${restaurantId}/orders?${params.toString()}`,
    {},
    "Failed to load restaurant orders",
  );
}

export async function acceptOwnerOrder(
  restaurantId: string,
  orderId: string,
): Promise<OwnerOrder> {
  return requestJson<OwnerOrder>(
    `/owner/restaurants/${restaurantId}/orders/${orderId}/accept`,
    { method: "POST" },
    "Failed to accept order",
  );
}

export async function rejectOwnerOrder(
  restaurantId: string,
  orderId: string,
  reason: string,
): Promise<OwnerOrder> {
  return requestJson<OwnerOrder>(
    `/owner/restaurants/${restaurantId}/orders/${orderId}/reject`,
    {
      method: "POST",
      body: JSON.stringify({ reason }),
    },
    "Failed to reject order",
  );
}

export async function markOwnerOrderPreparing(
  restaurantId: string,
  orderId: string,
): Promise<OwnerOrder> {
  return requestJson<OwnerOrder>(
    `/owner/restaurants/${restaurantId}/orders/${orderId}/preparing`,
    { method: "POST" },
    "Failed to mark order as preparing",
  );
}

export async function markOwnerOrderReady(
  restaurantId: string,
  orderId: string,
): Promise<OwnerOrder> {
  return requestJson<OwnerOrder>(
    `/owner/restaurants/${restaurantId}/orders/${orderId}/ready`,
    { method: "POST" },
    "Failed to mark order as ready",
  );
}

export async function login(email: string, password: string) {
  const response = await fetch(`${API_BASE_URL}/auth/login`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    credentials: "include",
    body: JSON.stringify({ email, password }),
  });

  if (!response.ok) {
    throw new Error(await readError(response, "Login failed"));
  }

  const data = await response.json();
  setToken(data.token);
  return data;
}

export async function registerUser(
  fullName: string,
  email: string,
  password: string,
) {
  const response = await fetch(`${API_BASE_URL}/auth/register`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    credentials: "include",
    body: JSON.stringify({ fullName, email, password }),
  });

  if (!response.ok) {
    throw new Error(
      await readError(response, "Registration failed. Email might already be in use."),
    );
  }

  return response.json();
}

export async function fetchMe(): Promise<UserMeResponse> {
  return requestJson<UserMeResponse>("/auth/me", {}, "Failed to fetch profile");
}

export async function fetchOnboardingStatus(): Promise<OwnerRestaurant | null> {
  const response = await fetch(`${API_BASE_URL}/restaurants/onboard/status`, {
    headers: getHeaders(),
    cache: "no-store",
  });
  if (response.status === 401) {
    handleUnauthorized();
  }
  if (response.status === 404) {
    return null;
  }
  if (!response.ok) {
    throw new Error(await readError(response, "Failed to fetch application status"));
  }
  return response.json() as Promise<OwnerRestaurant>;
}

export async function onboardRestaurant(
  payload: OnboardRestaurantPayload,
): Promise<OwnerRestaurant> {
  return requestJson<OwnerRestaurant>(
    "/restaurants/onboard",
    {
      method: "POST",
      body: JSON.stringify(payload),
    },
    "Failed to submit restaurant application",
  );
}

export async function fetchOwnerRestaurant(): Promise<OwnerRestaurant> {
  return requestJson<OwnerRestaurant>(
    "/owner/restaurants/me",
    {},
    "Failed to load your restaurant",
  );
}

export async function updateOwnerRestaurant(
  restaurantId: string,
  payload: UpdateRestaurantPayload,
): Promise<OwnerRestaurant> {
  return requestJson<OwnerRestaurant>(
    `/owner/restaurants/${restaurantId}`,
    {
      method: "PATCH",
      body: JSON.stringify(payload),
    },
    "Failed to update restaurant",
  );
}

export async function pauseOwnerRestaurant(
  restaurantId: string,
): Promise<OwnerRestaurant> {
  return requestJson<OwnerRestaurant>(
    `/owner/restaurants/${restaurantId}/pause`,
    { method: "POST" },
    "Failed to pause restaurant",
  );
}

export async function resumeOwnerRestaurant(
  restaurantId: string,
): Promise<OwnerRestaurant> {
  return requestJson<OwnerRestaurant>(
    `/owner/restaurants/${restaurantId}/resume`,
    { method: "POST" },
    "Failed to resume restaurant",
  );
}

export async function fetchOwnerCategories(
  restaurantId: string,
): Promise<MenuCategory[]> {
  return requestJson<MenuCategory[]>(
    `/owner/restaurants/${restaurantId}/categories`,
    {},
    "Failed to load categories",
  );
}

export async function createOwnerCategory(
  restaurantId: string,
  name: string,
  sortOrder: number,
): Promise<MenuCategory> {
  return requestJson<MenuCategory>(
    `/owner/restaurants/${restaurantId}/categories`,
    {
      method: "POST",
      body: JSON.stringify({ name, sortOrder }),
    },
    "Failed to create category",
  );
}

export async function updateOwnerCategory(
  restaurantId: string,
  categoryId: string,
  payload: { name?: string; sortOrder?: number },
): Promise<MenuCategory> {
  return requestJson<MenuCategory>(
    `/owner/restaurants/${restaurantId}/categories/${categoryId}`,
    {
      method: "PATCH",
      body: JSON.stringify(payload),
    },
    "Failed to update category",
  );
}

export async function deleteOwnerCategory(
  restaurantId: string,
  categoryId: string,
): Promise<void> {
  return requestJson<void>(
    `/owner/restaurants/${restaurantId}/categories/${categoryId}`,
    { method: "DELETE" },
    "Failed to delete category",
  );
}

export async function fetchOwnerMenuItems(
  restaurantId: string,
): Promise<MenuItemDto[]> {
  return requestJson<MenuItemDto[]>(
    `/owner/restaurants/${restaurantId}/menu-items`,
    {},
    "Failed to load menu items",
  );
}

export async function createOwnerMenuItem(
  restaurantId: string,
  payload: CreateMenuItemPayload,
): Promise<MenuItemDto> {
  return requestJson<MenuItemDto>(
    `/owner/restaurants/${restaurantId}/menu-items`,
    {
      method: "POST",
      body: JSON.stringify(payload),
    },
    "Failed to create menu item",
  );
}

export async function updateOwnerMenuItem(
  restaurantId: string,
  itemId: string,
  payload: UpdateMenuItemPayload,
): Promise<MenuItemDto> {
  return requestJson<MenuItemDto>(
    `/owner/restaurants/${restaurantId}/menu-items/${itemId}`,
    {
      method: "PATCH",
      body: JSON.stringify(payload),
    },
    "Failed to update menu item",
  );
}

export async function deleteOwnerMenuItem(
  restaurantId: string,
  itemId: string,
): Promise<void> {
  return requestJson<void>(
    `/owner/restaurants/${restaurantId}/menu-items/${itemId}`,
    { method: "DELETE" },
    "Failed to delete menu item",
  );
}

export function getApiBaseUrl() {
  return API_BASE_URL;
}

export async function fetchDriverOnboardingStatus(): Promise<DriverProfile | null> {
  const response = await fetch(`${API_BASE_URL}/driver/onboard/status`, {
    headers: getHeaders(),
    cache: "no-store",
  });
  if (response.status === 401) {
    handleUnauthorized();
  }
  if (response.status === 404) {
    return null;
  }
  if (!response.ok) {
    throw new Error(await readError(response, "Failed to fetch driver application status"));
  }
  return response.json() as Promise<DriverProfile>;
}

export async function onboardDriver(
  payload: OnboardDriverPayload,
): Promise<DriverProfile> {
  return requestJson<DriverProfile>(
    "/driver/onboard",
    {
      method: "POST",
      body: JSON.stringify(payload),
    },
    "Failed to submit driver application",
  );
}

export async function fetchDriverProfile(): Promise<DriverProfile> {
  return requestJson<DriverProfile>(
    "/driver/profile",
    {},
    "Failed to load driver profile",
  );
}

export async function updateDriverAvailability(
  online: boolean,
): Promise<DriverProfile> {
  return requestJson<DriverProfile>(
    "/driver/availability",
    {
      method: "PATCH",
      body: JSON.stringify({ online }),
    },
    "Failed to update driver availability",
  );
}

export async function updateDriverLocation(
  latitude: number,
  longitude: number,
): Promise<DriverProfile> {
  return requestJson<DriverProfile>(
    "/driver/location",
    {
      method: "POST",
      body: JSON.stringify({ latitude, longitude }),
    },
    "Failed to update driver location",
  );
}

export async function fetchDriverOrders(
  active?: boolean,
  page: number = 0,
  size: number = 20,
): Promise<PaginatedDriverOrdersResponse> {
  const params = new URLSearchParams({
    page: page.toString(),
    size: size.toString(),
  });
  if (typeof active === "boolean") {
    params.set("active", String(active));
  }
  return requestJson<PaginatedDriverOrdersResponse>(
    `/driver/orders?${params.toString()}`,
    {},
    "Failed to load driver orders",
  );
}

export async function pickupDriverOrder(orderId: string): Promise<DriverOrder> {
  return requestJson<DriverOrder>(
    `/driver/orders/${orderId}/pickup`,
    { method: "POST" },
    "Failed to mark order as picked up",
  );
}

export async function deliverDriverOrder(orderId: string): Promise<DriverOrder> {
  return requestJson<DriverOrder>(
    `/driver/orders/${orderId}/deliver`,
    { method: "POST" },
    "Failed to mark order as delivered",
  );
}

export async function fetchOrderDelivery(
  orderId: string,
): Promise<CustomerDeliveryInfo> {
  return requestJson<CustomerDeliveryInfo>(
    `/orders/${orderId}/delivery`,
    {},
    "Failed to load delivery status",
  );
}

export type PaginatedResult<T> = {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  empty: boolean;
};

export type AdminRestaurant = {
  id: string;
  ownerUserId: string;
  name: string;
  slug: string;
  cuisine: string | null;
  addressLine: string;
  status: string;
  paused: boolean;
  rejectionReason: string | null;
  suspensionReason: string | null;
  createdAt: string;
  updatedAt: string;
};

export type AdminDriver = {
  id: string;
  userId: string;
  fullName: string;
  vehicleType: string;
  licenseNumber: string;
  status: string;
  suspensionReason: string | null;
  hasLocation: boolean;
  lastLocationAt: string | null;
  availableSince: string | null;
  createdAt: string;
  hasActiveDelivery: boolean;
  warning: string | null;
};

export type AdminUser = {
  id: string;
  email: string;
  fullName: string;
  role: string;
  status: string;
  createdAt: string;
};

export type AdminOrderItem = {
  name: string;
  quantity: number;
  priceInCents: number;
};

export type AdminOrder = {
  id: string;
  restaurantId: string;
  restaurantName: string;
  customerUserId: string;
  customerFirstName: string;
  deliveryPartnerId: string | null;
  driverFirstName: string | null;
  deliveryStatus: string | null;
  status: string;
  totalAmountInCents: number;
  deliveryAddress: string;
  rejectionReason: string | null;
  createdAt: string;
  paidAt: string | null;
  acceptedAt: string | null;
  preparingAt: string | null;
  readyAt: string | null;
  cancelledAt: string | null;
  items: AdminOrderItem[];
};

export type AdminMetrics = {
  from: string;
  to: string;
  ordersByStatus: Record<string, number>;
  gmvInCents: number;
  refundedTotalInCents: number;
  activeRestaurants: number;
  onlineDrivers: number;
  busyDrivers: number;
  usersByRole: Record<string, number>;
};

export type AdminAuditLog = {
  id: string;
  actorUserId: string;
  action: string;
  targetType: string;
  targetId: string;
  reason: string | null;
  createdAt: string;
};

export async function fetchAdminRestaurants(filters?: {
  status?: string;
  q?: string;
  page?: number;
  size?: number;
}): Promise<PaginatedResult<AdminRestaurant>> {
  const params = new URLSearchParams({
    page: String(filters?.page ?? 0),
    size: String(filters?.size ?? 20),
  });
  if (filters?.status) params.set("status", filters.status);
  if (filters?.q && filters.q.trim().length >= 2) params.set("q", filters.q.trim());
  return requestJson<PaginatedResult<AdminRestaurant>>(
    `/admin/restaurants?${params.toString()}`,
    {},
    "Failed to load restaurants",
  );
}

export async function approveAdminRestaurant(id: string): Promise<AdminRestaurant> {
  return requestJson<AdminRestaurant>(
    `/admin/restaurants/${id}/approve`,
    { method: "POST" },
    "Failed to approve restaurant",
  );
}

export async function rejectAdminRestaurant(
  id: string,
  reason: string,
): Promise<AdminRestaurant> {
  return requestJson<AdminRestaurant>(
    `/admin/restaurants/${id}/reject`,
    { method: "POST", body: JSON.stringify({ reason }) },
    "Failed to reject restaurant",
  );
}

export async function suspendAdminRestaurant(
  id: string,
  reason: string,
): Promise<AdminRestaurant> {
  return requestJson<AdminRestaurant>(
    `/admin/restaurants/${id}/suspend`,
    { method: "POST", body: JSON.stringify({ reason }) },
    "Failed to suspend restaurant",
  );
}

export async function reinstateAdminRestaurant(id: string): Promise<AdminRestaurant> {
  return requestJson<AdminRestaurant>(
    `/admin/restaurants/${id}/reinstate`,
    { method: "POST" },
    "Failed to reinstate restaurant",
  );
}

export async function fetchAdminDrivers(filters?: {
  status?: string;
  page?: number;
  size?: number;
}): Promise<PaginatedResult<AdminDriver>> {
  const params = new URLSearchParams({
    page: String(filters?.page ?? 0),
    size: String(filters?.size ?? 20),
  });
  if (filters?.status) params.set("status", filters.status);
  return requestJson<PaginatedResult<AdminDriver>>(
    `/admin/drivers?${params.toString()}`,
    {},
    "Failed to load drivers",
  );
}

export async function approveAdminDriver(id: string): Promise<AdminDriver> {
  return requestJson<AdminDriver>(
    `/admin/drivers/${id}/approve`,
    { method: "POST" },
    "Failed to approve driver",
  );
}

export async function suspendAdminDriver(
  id: string,
  reason: string,
): Promise<AdminDriver> {
  return requestJson<AdminDriver>(
    `/admin/drivers/${id}/suspend`,
    { method: "POST", body: JSON.stringify({ reason }) },
    "Failed to suspend driver",
  );
}

export async function reinstateAdminDriver(id: string): Promise<AdminDriver> {
  return requestJson<AdminDriver>(
    `/admin/drivers/${id}/reinstate`,
    { method: "POST" },
    "Failed to reinstate driver",
  );
}

export async function fetchAdminUsers(filters?: {
  role?: string;
  status?: string;
  q?: string;
  page?: number;
  size?: number;
}): Promise<PaginatedResult<AdminUser>> {
  const params = new URLSearchParams({
    page: String(filters?.page ?? 0),
    size: String(filters?.size ?? 20),
  });
  if (filters?.role) params.set("role", filters.role);
  if (filters?.status) params.set("status", filters.status);
  if (filters?.q && filters.q.trim().length >= 2) params.set("q", filters.q.trim());
  return requestJson<PaginatedResult<AdminUser>>(
    `/admin/users?${params.toString()}`,
    {},
    "Failed to load users",
  );
}

export async function suspendAdminUser(
  id: string,
  reason?: string,
): Promise<AdminUser> {
  return requestJson<AdminUser>(
    `/admin/users/${id}/suspend`,
    { method: "POST", body: JSON.stringify({ reason: reason ?? "" }) },
    "Failed to suspend user",
  );
}

export async function activateAdminUser(
  id: string,
  reason?: string,
): Promise<AdminUser> {
  return requestJson<AdminUser>(
    `/admin/users/${id}/activate`,
    { method: "POST", body: JSON.stringify({ reason: reason ?? "" }) },
    "Failed to activate user",
  );
}

export async function fetchAdminOrders(filters?: {
  status?: string;
  restaurantId?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}): Promise<PaginatedResult<AdminOrder>> {
  const params = new URLSearchParams({
    page: String(filters?.page ?? 0),
    size: String(filters?.size ?? 20),
  });
  if (filters?.status) params.set("status", filters.status);
  if (filters?.restaurantId) params.set("restaurantId", filters.restaurantId);
  if (filters?.from) params.set("from", filters.from);
  if (filters?.to) params.set("to", filters.to);
  return requestJson<PaginatedResult<AdminOrder>>(
    `/admin/orders?${params.toString()}`,
    {},
    "Failed to load orders",
  );
}

export async function fetchAdminOrder(id: string): Promise<AdminOrder> {
  return requestJson<AdminOrder>(
    `/admin/orders/${id}`,
    {},
    "Failed to load order details",
  );
}

export async function forceCancelAdminOrder(
  id: string,
  reason: string,
): Promise<AdminOrder> {
  return requestJson<AdminOrder>(
    `/admin/orders/${id}/force-cancel`,
    { method: "POST", body: JSON.stringify({ reason }) },
    "Failed to force-cancel order",
  );
}

export async function releaseAdminOrderDriver(
  id: string,
  reason: string,
): Promise<AdminOrder> {
  return requestJson<AdminOrder>(
    `/admin/orders/${id}/release-driver`,
    { method: "POST", body: JSON.stringify({ reason }) },
    "Failed to release assigned driver",
  );
}

export async function fetchAdminMetrics(filters?: {
  from?: string;
  to?: string;
}): Promise<AdminMetrics> {
  const params = new URLSearchParams();
  if (filters?.from) params.set("from", filters.from);
  if (filters?.to) params.set("to", filters.to);
  const qs = params.toString();
  return requestJson<AdminMetrics>(
    `/admin/metrics${qs ? `?${qs}` : ""}`,
    {},
    "Failed to load metrics",
  );
}

export async function fetchAdminAuditLogs(filters?: {
  action?: string;
  targetType?: string;
  page?: number;
  size?: number;
}): Promise<PaginatedResult<AdminAuditLog>> {
  const params = new URLSearchParams({
    page: String(filters?.page ?? 0),
    size: String(filters?.size ?? 20),
  });
  if (filters?.action) params.set("action", filters.action);
  if (filters?.targetType) params.set("targetType", filters.targetType);
  return requestJson<PaginatedResult<AdminAuditLog>>(
    `/admin/audit-logs?${params.toString()}`,
    {},
    "Failed to load audit logs",
  );
}

export type NotificationItem = {
  id: string;
  type: string;
  title: string;
  body: string;
  createdAt: string;
  read: boolean;
};

export async function fetchNotifications(
  unreadOnly: boolean = false,
  page: number = 0,
  size: number = 20,
): Promise<PaginatedResult<NotificationItem>> {
  const params = new URLSearchParams({
    unreadOnly: String(unreadOnly),
    page: String(page),
    size: String(size),
  });
  return requestJson<PaginatedResult<NotificationItem>>(
    `/notifications?${params.toString()}`,
    {},
    "Failed to load notifications",
  );
}

export async function fetchUnreadNotificationCount(): Promise<{ count: number }> {
  return requestJson<{ count: number }>(
    "/notifications/unread-count",
    {},
    "Failed to load unread notification count",
  );
}

export async function markNotificationRead(id: string): Promise<NotificationItem> {
  const res = await requestJson<NotificationItem>(
    `/notifications/${id}/read`,
    { method: "POST" },
    "Failed to mark notification as read",
  );
  if (typeof window !== "undefined") {
    window.dispatchEvent(new Event("notifications-change"));
  }
  return res;
}

export async function markAllNotificationsRead(): Promise<{ updated: number }> {
  const res = await requestJson<{ updated: number }>(
    "/notifications/read-all",
    { method: "POST" },
    "Failed to mark all notifications as read",
  );
  if (typeof window !== "undefined") {
    window.dispatchEvent(new Event("notifications-change"));
  }
  return res;
}
