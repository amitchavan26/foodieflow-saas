import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import Navbar from "@/components/Navbar";
import { CartProvider, resetCartCacheForTest } from "@/context/CartContext";
import * as api from "@/lib/api";
import { removeToken, setToken } from "@/lib/auth";

const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  usePathname: () => "/",
  useRouter: () => ({ push: pushMock, replace: pushMock, back: vi.fn() }),
}));

describe("Navbar role links and bell polling", () => {
  beforeEach(() => {
    localStorage.clear();
    resetCartCacheForTest();
    pushMock.mockReset();
    Object.defineProperty(document, "visibilityState", {
      configurable: true,
      value: "visible",
    });
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it("renders role-appropriate links from /auth/me", async () => {
    setToken("owner-jwt");
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "u1",
      email: "owner@test.com",
      fullName: "Pizza Owner",
      role: "RESTAURANT_OWNER",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchUnreadNotificationCount").mockResolvedValue({ count: 2 });

    render(
      <CartProvider>
        <Navbar />
      </CartProvider>,
    );

    expect(await screen.findByRole("link", { name: "Owner Dashboard" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Order Board" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Admin Console" })).not.toBeInTheDocument();
    expect(screen.getByTestId("unread-badge")).toHaveTextContent("2");
  });

  it("pauses unread-count polling while tab is hidden and refreshes when visible", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    setToken("cust-jwt");
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "u2",
      email: "cust@test.com",
      fullName: "Asha Rao",
      role: "CUSTOMER",
      status: "ACTIVE",
    });
    const unreadSpy = vi
      .spyOn(api, "fetchUnreadNotificationCount")
      .mockResolvedValue({ count: 1 });

    render(
      <CartProvider>
        <Navbar />
      </CartProvider>,
    );

    await waitFor(() => expect(unreadSpy).toHaveBeenCalledTimes(1));

    Object.defineProperty(document, "visibilityState", {
      configurable: true,
      value: "hidden",
    });
    await vi.advanceTimersByTimeAsync(60_000);
    expect(unreadSpy).toHaveBeenCalledTimes(1);

    Object.defineProperty(document, "visibilityState", {
      configurable: true,
      value: "visible",
    });
    document.dispatchEvent(new Event("visibilitychange"));
    await waitFor(() => expect(unreadSpy).toHaveBeenCalledTimes(2));

    await vi.advanceTimersByTimeAsync(30_000);
    await waitFor(() => expect(unreadSpy).toHaveBeenCalledTimes(3));
  });

  it("renders notification content safely as text and clears auth on logout", async () => {
    const user = userEvent.setup();
    setToken("cust-jwt");
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "u3",
      email: "cust@test.com",
      fullName: "Asha Rao",
      role: "CUSTOMER",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchUnreadNotificationCount").mockResolvedValue({ count: 1 });
    vi.spyOn(api, "fetchNotifications").mockResolvedValue({
      content: [
        {
          id: "n1",
          type: "ORDER_REJECTED",
          title: "Order rejected",
          body: "<img src=x onerror=alert(1)>",
          createdAt: "2026-12-12T05:00:00Z",
          read: false,
        },
      ],
      page: 0,
      size: 5,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });

    render(
      <CartProvider>
        <Navbar />
      </CartProvider>,
    );

    await screen.findByRole("link", { name: "Orders" });
    await user.click(screen.getByRole("button", { name: "Notifications" }));
    expect(await screen.findByText("<img src=x onerror=alert(1)>")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /Asha/ }));
    await user.click(screen.getByRole("menuitem", { name: /Sign out/ }));
    expect(localStorage.getItem("foodieflow_jwt")).toBeNull();
    expect(pushMock).toHaveBeenCalledWith("/");
    removeToken();
  });
});
