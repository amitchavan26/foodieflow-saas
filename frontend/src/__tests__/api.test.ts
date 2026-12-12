import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  ApiError,
  fetchOrder,
  fetchRestaurants,
  resolveApiBaseUrl,
  verifyOrderPayment,
} from "@/lib/api";
import { getToken, setToken } from "@/lib/auth";

describe("api client", () => {
  const originalFetch = global.fetch;

  beforeEach(() => {
    localStorage.clear();
  });

  afterEach(() => {
    global.fetch = originalFetch;
    vi.restoreAllMocks();
  });

  it("resolves API base URL in dev and enforces env var in production", () => {
    expect(resolveApiBaseUrl(undefined, "development")).toBe(
      "http://localhost:8081/api/v1",
    );
    expect(resolveApiBaseUrl("https://api.example.com/api/v1/", "production")).toBe(
      "https://api.example.com/api/v1",
    );
    expect(() => resolveApiBaseUrl("", "production")).toThrow(
      /NEXT_PUBLIC_API_URL/,
    );
  });

  it("maps validation details from server JSON responses into ApiError", async () => {
    setToken("jwt-abc");
    global.fetch = vi.fn().mockResolvedValue(
      new Response(
        JSON.stringify({
          message: "Validation failed",
          details: { deliveryAddress: "Delivery address is required" },
        }),
        { status: 400, headers: { "Content-Type": "application/json" } },
      ),
    ) as typeof fetch;

    await expect(
      verifyOrderPayment("ord-1", { razorpayPaymentId: "p", razorpaySignature: "s" }),
    ).rejects.toMatchObject({
      name: "ApiError",
      status: 400,
      message: "Delivery address is required",
    } satisfies Partial<ApiError>);

    expect(global.fetch).toHaveBeenCalledWith(
      expect.stringMatching(/\/orders\/ord-1\/verify-payment$/),
      expect.objectContaining({
        method: "POST",
        headers: expect.objectContaining({
          Authorization: "Bearer jwt-abc",
        }),
      }),
    );
  });

  it("clears token, dispatches auth-change, and redirects to /login on 401", async () => {
    setToken("expired-jwt");
    const authSpy = vi.fn();
    window.addEventListener("auth-change", authSpy);

    const replaceSpy = vi.fn();
    const originalLocation = window.location;
    Object.defineProperty(window, "location", {
      configurable: true,
      value: { pathname: "/profile/orders", replace: replaceSpy },
    });

    global.fetch = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ message: "Unauthorized" }), { status: 401 }),
    ) as typeof fetch;

    try {
      await expect(fetchOrder("ord-1")).rejects.toMatchObject({ status: 401 });
      expect(getToken()).toBeNull();
      expect(authSpy).toHaveBeenCalled();
      expect(replaceSpy).toHaveBeenCalledWith("/login");
    } finally {
      window.removeEventListener("auth-change", authSpy);
      Object.defineProperty(window, "location", {
        configurable: true,
        value: originalLocation,
      });
    }
  });

  it("passes q (>=2 chars) and cuisine filters to fetchRestaurants", async () => {
    global.fetch = vi
      .fn()
      .mockImplementation(async () => new Response(JSON.stringify([]), { status: 200 })) as typeof fetch;

    await fetchRestaurants({
      lat: 18.5204,
      lng: 73.8567,
      radiusMeters: 5000,
      q: "a",
      cuisine: "Italian",
    });

    const calledUrl = (global.fetch as ReturnType<typeof vi.fn>).mock.calls[0][0] as string;
    expect(calledUrl).toContain("lat=18.5204");
    expect(calledUrl).toContain("lng=73.8567");
    expect(calledUrl).toContain("cuisine=Italian");
    expect(calledUrl).not.toContain("q=a");

    await fetchRestaurants({ q: "Pizza" });
    const secondUrl = (global.fetch as ReturnType<typeof vi.fn>).mock.calls[1][0] as string;
    expect(secondUrl).toContain("q=Pizza");
  });
});
