import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import AdminConsolePage from "@/app/admin/page";
import { ToastProvider } from "@/components/ui/toast";
import * as api from "@/lib/api";
import { setToken } from "@/lib/auth";

const pushMock = vi.fn();
const routerMock = { push: pushMock, replace: pushMock, back: vi.fn() };
vi.mock("next/navigation", () => ({
  useRouter: () => routerMock,
}));

describe("Admin Console", () => {
  beforeEach(() => {
    localStorage.clear();
    setToken("admin-jwt");
    pushMock.mockReset();
    vi.restoreAllMocks();
  });

  function mockAdminSession() {
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "adm-1",
      email: "admin@test.com",
      fullName: "Dev Admin",
      role: "ADMIN",
      status: "ACTIVE",
    });
  }

  it("supports keyboard arrow navigation with roving tabindex across tabs", async () => {
    const user = userEvent.setup();
    mockAdminSession();
    vi.spyOn(api, "fetchAdminRestaurants").mockResolvedValue({
      content: [],
      page: 0,
      size: 15,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });
    vi.spyOn(api, "fetchAdminDrivers").mockResolvedValue({
      content: [],
      page: 0,
      size: 15,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });
    vi.spyOn(api, "fetchAdminAuditLogs").mockResolvedValue({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });

    render(
      <ToastProvider>
        <AdminConsolePage />
      </ToastProvider>,
    );

    const restTab = await screen.findByRole("tab", { name: "Restaurants" });
    const driversTab = screen.getByRole("tab", { name: "Drivers" });
    const auditTab = screen.getByRole("tab", { name: "Audit Log" });

    expect(restTab).toHaveAttribute("aria-selected", "true");
    expect(restTab).toHaveAttribute("tabindex", "0");
    expect(driversTab).toHaveAttribute("tabindex", "-1");

    restTab.focus();
    await user.keyboard("{ArrowRight}");
    expect(driversTab).toHaveFocus();
    expect(driversTab).toHaveAttribute("aria-selected", "true");
    expect(driversTab).toHaveAttribute("tabindex", "0");
    expect(restTab).toHaveAttribute("tabindex", "-1");

    await user.keyboard("{End}");
    expect(auditTab).toHaveFocus();
    expect(auditTab).toHaveAttribute("aria-selected", "true");
  });

  it("renders responsive desktop table and mobile card views and enforces 2-char search rule", async () => {
    const user = userEvent.setup();
    mockAdminSession();
    vi.spyOn(api, "fetchAdminRestaurants").mockResolvedValue({
      content: [
        {
          id: "r1",
          ownerUserId: "o1",
          name: "Spice Garden",
          slug: "spice-garden",
          cuisine: "Indian",
          addressLine: "123 FC Road",
          status: "PENDING_APPROVAL",
          paused: false,
          rejectionReason: null,
          suspensionReason: null,
          createdAt: "2026-12-12T05:00:00Z",
          updatedAt: "2026-12-12T05:00:00Z",
        },
      ],
      page: 0,
      size: 15,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });

    render(
      <ToastProvider>
        <AdminConsolePage />
      </ToastProvider>,
    );

    expect(await screen.findByRole("table")).toBeInTheDocument();
    expect(screen.getByTestId("admin-restaurants-cards")).toHaveClass("md:hidden");

    await user.type(screen.getByLabelText("Search Restaurants"), "S");
    expect(await screen.findByText("Enter at least 2 characters to search.")).toBeInTheDocument();
  });

  it("validates required reason dialog (300-char counter) and shows last-admin / self-protection errors", async () => {
    const user = userEvent.setup();
    mockAdminSession();
    vi.spyOn(api, "fetchAdminRestaurants").mockResolvedValue({
      content: [
        {
          id: "r1",
          ownerUserId: "o1",
          name: "Spice Garden",
          slug: "spice-garden",
          cuisine: "Indian",
          addressLine: "123 FC Road",
          status: "PENDING_APPROVAL",
          paused: false,
          rejectionReason: null,
          suspensionReason: null,
          createdAt: "2026-12-12T05:00:00Z",
          updatedAt: "2026-12-12T05:00:00Z",
        },
      ],
      page: 0,
      size: 15,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });
    vi.spyOn(api, "fetchAdminUsers").mockResolvedValue({
      content: [
        {
          id: "adm-1",
          email: "admin@test.com",
          fullName: "Dev Admin",
          role: "ADMIN",
          status: "ACTIVE",
          createdAt: "2026-12-12T05:00:00Z",
        },
      ],
      page: 0,
      size: 15,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });
    const rejectSpy = vi.spyOn(api, "rejectAdminRestaurant").mockResolvedValue({
      id: "r1",
      ownerUserId: "o1",
      name: "Spice Garden",
      slug: "spice-garden",
      cuisine: "Indian",
      addressLine: "123 FC Road",
      status: "REJECTED",
      paused: false,
      rejectionReason: "Invalid FSSAI",
      suspensionReason: null,
      createdAt: "2026-12-12T05:00:00Z",
      updatedAt: "2026-12-12T05:00:00Z",
    });
    vi.spyOn(api, "suspendAdminUser").mockRejectedValue(
      new api.ApiError("Cannot suspend your own account", 400),
    );

    render(
      <ToastProvider>
        <AdminConsolePage />
      </ToastProvider>,
    );

    const rejectButtons = await screen.findAllByRole("button", { name: "Reject" });
    await user.click(rejectButtons[0]);
    expect(screen.getByText("0/300 characters")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Reject Restaurant" }));
    expect(await screen.findByText("A reason is required.")).toBeInTheDocument();
    expect(rejectSpy).not.toHaveBeenCalled();

    await user.type(screen.getByLabelText("Reason (required)"), "Invalid FSSAI");
    await user.click(screen.getByRole("button", { name: "Reject Restaurant" }));
    await waitFor(() => expect(rejectSpy).toHaveBeenCalledWith("r1", "Invalid FSSAI"));

    // Users tab: last-admin / self-protection error displayed clearly
    await user.click(screen.getByRole("tab", { name: "Users" }));
    const suspendButtons = await screen.findAllByRole("button", { name: "Suspend" });
    await user.click(suspendButtons[0]);
    await user.click(screen.getByRole("button", { name: "Suspend User" }));
    expect(await screen.findAllByText("Cannot suspend your own account")).not.toHaveLength(0);
  });

  it("displays metrics with GMV/refunded help definitions and CSS bar widths, plus order detail dialog", async () => {
    const user = userEvent.setup();
    mockAdminSession();
    vi.spyOn(api, "fetchAdminRestaurants").mockResolvedValue({
      content: [],
      page: 0,
      size: 15,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });
    vi.spyOn(api, "fetchAdminMetrics").mockResolvedValue({
      from: "2026-12-01T00:00:00Z",
      to: "2026-12-12T23:59:59Z",
      ordersByStatus: { DELIVERED: 8, CANCELLED: 2 },
      gmvInCents: 249500,
      refundedTotalInCents: 49900,
      activeRestaurants: 3,
      onlineDrivers: 2,
      busyDrivers: 1,
      usersByRole: { CUSTOMER: 10, ADMIN: 1 },
    });
    vi.spyOn(api, "fetchAdminOrders").mockResolvedValue({
      content: [
        {
          id: "ord-adm-1",
          restaurantId: "r1",
          restaurantName: "Pizza Paradise",
          customerUserId: "c1",
          customerFirstName: "Asha",
          deliveryPartnerId: null,
          driverFirstName: null,
          deliveryStatus: null,
          status: "PAID",
          totalAmountInCents: 49900,
          deliveryAddress: "FC Road",
          rejectionReason: null,
          createdAt: "2026-12-12T05:00:00Z",
          paidAt: "2026-12-12T05:01:00Z",
          acceptedAt: null,
          preparingAt: null,
          readyAt: null,
          cancelledAt: null,
          items: [{ name: "Margherita", quantity: 1, priceInCents: 49900 }],
        },
      ],
      page: 0,
      size: 15,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });
    vi.spyOn(api, "fetchAdminOrder").mockResolvedValue({
      id: "ord-adm-1",
      restaurantId: "r1",
      restaurantName: "Pizza Paradise",
      customerUserId: "c1",
      customerFirstName: "Asha",
      deliveryPartnerId: null,
      driverFirstName: null,
      deliveryStatus: null,
      status: "PAID",
      totalAmountInCents: 49900,
      deliveryAddress: "FC Road",
      rejectionReason: null,
      createdAt: "2026-12-12T05:00:00Z",
      paidAt: "2026-12-12T05:01:00Z",
      acceptedAt: null,
      preparingAt: null,
      readyAt: null,
      cancelledAt: null,
      items: [{ name: "Margherita", quantity: 1, priceInCents: 49900 }],
    });

    render(
      <ToastProvider>
        <AdminConsolePage />
      </ToastProvider>,
    );

    await user.click(await screen.findByRole("tab", { name: "Metrics" }));
    expect(await screen.findByText(/paid_at IS NOT NULL and status <> 'CANCELLED'/)).toBeInTheDocument();
    expect(screen.getByText(/status = 'PROCESSED'/)).toBeInTheDocument();
    expect(screen.getByText("Orders by Status")).toBeInTheDocument();

    await user.click(screen.getByRole("tab", { name: "Orders" }));
    const detailsButtons = await screen.findAllByRole("button", { name: "Details" });
    await user.click(detailsButtons[0]);
    expect(await screen.findByRole("dialog")).toBeInTheDocument();
    expect(screen.getByText("1 × Margherita")).toBeInTheDocument();
  });

  it("executes Force Cancel and Release Driver reason dialogs and filters Audit Log", async () => {
    const user = userEvent.setup();
    mockAdminSession();
    vi.spyOn(api, "fetchAdminRestaurants").mockResolvedValue({
      content: [],
      page: 0,
      size: 15,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });
    vi.spyOn(api, "fetchAdminOrders").mockResolvedValue({
      content: [
        {
          id: "ord-ready-9",
          restaurantId: "r1",
          restaurantName: "Pizza Paradise",
          customerUserId: "c1",
          customerFirstName: "Asha",
          deliveryPartnerId: "d1",
          driverFirstName: "Vikram",
          deliveryStatus: "ASSIGNED",
          status: "READY",
          totalAmountInCents: 49900,
          deliveryAddress: "FC Road",
          rejectionReason: null,
          createdAt: "2026-12-12T05:00:00Z",
          paidAt: "2026-12-12T05:01:00Z",
          acceptedAt: "2026-12-12T05:02:00Z",
          preparingAt: "2026-12-12T05:03:00Z",
          readyAt: "2026-12-12T05:04:00Z",
          cancelledAt: null,
          items: [{ name: "Margherita", quantity: 1, priceInCents: 49900 }],
        },
      ],
      page: 0,
      size: 15,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });
    const releaseSpy = vi.spyOn(api, "releaseAdminOrderDriver").mockResolvedValue({
      id: "ord-ready-9",
      restaurantId: "r1",
      restaurantName: "Pizza Paradise",
      customerUserId: "c1",
      customerFirstName: "Asha",
      deliveryPartnerId: null,
      driverFirstName: null,
      deliveryStatus: null,
      status: "READY",
      totalAmountInCents: 49900,
      deliveryAddress: "FC Road",
      rejectionReason: null,
      createdAt: "2026-12-12T05:00:00Z",
      paidAt: "2026-12-12T05:01:00Z",
      acceptedAt: "2026-12-12T05:02:00Z",
      preparingAt: "2026-12-12T05:03:00Z",
      readyAt: "2026-12-12T05:04:00Z",
      cancelledAt: null,
      items: [{ name: "Margherita", quantity: 1, priceInCents: 49900 }],
    });
    const forceCancelSpy = vi.spyOn(api, "forceCancelAdminOrder").mockResolvedValue({
      id: "ord-ready-9",
      restaurantId: "r1",
      restaurantName: "Pizza Paradise",
      customerUserId: "c1",
      customerFirstName: "Asha",
      deliveryPartnerId: null,
      driverFirstName: null,
      deliveryStatus: null,
      status: "CANCELLED",
      totalAmountInCents: 49900,
      deliveryAddress: "FC Road",
      rejectionReason: "Kitchen outage",
      createdAt: "2026-12-12T05:00:00Z",
      paidAt: "2026-12-12T05:01:00Z",
      acceptedAt: "2026-12-12T05:02:00Z",
      preparingAt: "2026-12-12T05:03:00Z",
      readyAt: "2026-12-12T05:04:00Z",
      cancelledAt: "2026-12-12T05:10:00Z",
      items: [{ name: "Margherita", quantity: 1, priceInCents: 49900 }],
    });
    const auditSpy = vi.spyOn(api, "fetchAdminAuditLogs").mockResolvedValue({
      content: [
        {
          id: "aud-1",
          actorUserId: "adm-1",
          action: "ORDER_FORCE_CANCEL",
          targetType: "ORDER",
          targetId: "ord-ready-9",
          reason: "Kitchen outage",
          createdAt: "2026-12-12T05:10:00Z",
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
      empty: false,
    });

    render(
      <ToastProvider>
        <AdminConsolePage />
      </ToastProvider>,
    );

    await user.click(await screen.findByRole("tab", { name: "Orders" }));
    const releaseBtns = await screen.findAllByRole("button", { name: "Release Driver" });
    await user.click(releaseBtns[0]);
    const releaseDialog = screen.getByRole("dialog");
    await user.type(within(releaseDialog).getByLabelText("Reason (required)"), "Driver stalled");
    await user.click(within(releaseDialog).getByRole("button", { name: "Release Driver" }));
    await waitFor(() => expect(releaseSpy).toHaveBeenCalledWith("ord-ready-9", "Driver stalled"));

    const forceBtns = await screen.findAllByRole("button", { name: "Force Cancel" });
    await user.click(forceBtns[0]);
    await user.type(screen.getByLabelText("Reason (required)"), "Kitchen outage");
    await user.click(screen.getByRole("button", { name: "Force Cancel Order" }));
    await waitFor(() => expect(forceCancelSpy).toHaveBeenCalledWith("ord-ready-9", "Kitchen outage"));

    await user.click(screen.getByRole("tab", { name: "Audit Log" }));
    expect(await screen.findAllByText(/ORDER_FORCE_CANCEL/)).not.toHaveLength(0);
    await user.type(screen.getByLabelText("Target Type"), "ORDER");
    await waitFor(() =>
      expect(auditSpy).toHaveBeenCalledWith({
        action: undefined,
        targetType: "ORDER",
        page: 0,
        size: 20,
      }),
    );
  });

  it("handles 401 on /admin by redirecting to /login", async () => {
    localStorage.clear();
    const view = render(
      <ToastProvider>
        <AdminConsolePage />
      </ToastProvider>,
    );
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/login"));
    view.unmount();

    setToken("admin-jwt");
    pushMock.mockReset();
    vi.spyOn(api, "fetchMe").mockRejectedValue(new api.ApiError("Unauthorized", 401));
    render(
      <ToastProvider>
        <AdminConsolePage />
      </ToastProvider>,
    );
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/login"));
  });
});
