import { getToken, removeToken, setToken } from "@/lib/auth";

function getApiBaseUrlEnv() {
  const url = process.env.NEXT_PUBLIC_API_URL;
  if (!url || url.trim() === "") {
    if (process.env.NODE_ENV === "production") {
      throw new Error(
        "FATAL: NEXT_PUBLIC_API_URL environment variable is missing in production.",
      );
    }
    return "http://localhost:8081/api/v1";
  }
  return url.replace(/\/$/, "");
}

const API_BASE_URL = getApiBaseUrlEnv();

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

async function readError(response: Response, fallback: string) {
  const errorData = await response.json().catch(() => ({}));
  return (errorData as { message?: string }).message || fallback;
}

function handleUnauthorized(): never {
  removeToken();
  if (typeof window !== "undefined") {
    window.dispatchEvent(new Event("auth-change"));
    if (!window.location.pathname.startsWith("/login")) {
      window.location.replace("/login");
    }
  }
  throw new Error("Unauthorized");
}

export async function fetchRestaurants(
  lat?: number,
  lng?: number,
  radiusMeters: number = 5000,
) {
  const url = new URL(`${API_BASE_URL}/restaurants`);
  if (lat !== undefined && lng !== undefined) {
    url.searchParams.append("lat", lat.toString());
    url.searchParams.append("lng", lng.toString());
    url.searchParams.append("radiusMeters", radiusMeters.toString());
  }

  const response = await fetch(url.toString(), {
    headers: getHeaders(),
    cache: "no-store",
  });

  if (!response.ok) {
    throw new Error(await readError(response, "Failed to fetch restaurants"));
  }

  return response.json();
}

export async function createOrder(
  restaurantId: string,
  payload: CreateOrderPayload,
): Promise<CreateOrderResponse> {
  const response = await fetch(
    `${API_BASE_URL}/restaurants/${restaurantId}/orders`,
    {
      method: "POST",
      headers: getHeaders(),
      body: JSON.stringify(payload),
    },
  );

  if (response.status === 401) {
    handleUnauthorized();
  }
  if (!response.ok) {
    throw new Error(await readError(response, "Failed to create order"));
  }

  return response.json();
}

export async function fetchMyOrders(
  page: number = 0,
  size: number = 20,
): Promise<PaginatedOrdersResponse> {
  const url = new URL(`${API_BASE_URL}/orders/my-orders`);
  url.searchParams.append("page", page.toString());
  url.searchParams.append("size", size.toString());

  const response = await fetch(url.toString(), {
    headers: getHeaders(),
    cache: "no-store",
  });

  if (response.status === 401) {
    handleUnauthorized();
  }
  if (!response.ok) {
    throw new Error(await readError(response, "Failed to fetch orders"));
  }

  return response.json();
}

export async function fetchOrder(orderId: string): Promise<OrderHistory> {
  const response = await fetch(`${API_BASE_URL}/orders/${orderId}`, {
    headers: getHeaders(),
    cache: "no-store",
  });

  if (response.status === 401) {
    handleUnauthorized();
  }
  if (!response.ok) {
    throw new Error(await readError(response, "Failed to fetch order"));
  }

  return response.json();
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

export async function fetchMenuItems(restaurantId: string) {
  const response = await fetch(
    `${API_BASE_URL}/restaurants/${restaurantId}/menu-items`,
    {
      headers: getHeaders(),
      cache: "no-store",
    },
  );

  if (!response.ok) {
    throw new Error(await readError(response, "Failed to fetch menu items"));
  }

  return response.json();
}

export function getApiBaseUrl() {
  return API_BASE_URL;
}
