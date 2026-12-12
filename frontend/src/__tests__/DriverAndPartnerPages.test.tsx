import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import DriverDashboardPage from "@/app/driver/page";
import PartnerRestaurantPage from "@/app/partner/restaurant/page";
import PartnerDriverPage from "@/app/partner/driver/page";
import { ToastProvider } from "@/components/ui/toast";
import * as api from "@/lib/api";
import { removeToken, setToken } from "@/lib/auth";

const pushMock = vi.fn();
const routerMock = { push: pushMock, replace: pushMock, back: vi.fn() };
vi.mock("next/navigation", () => ({
  useRouter: () => routerMock,
}));

describe("Driver Hub and Partner Onboarding Pages", () => {
  beforeEach(() => {
    localStorage.clear();
    setToken("test-jwt");
    pushMock.mockReset();
    vi.restoreAllMocks();
    Object.defineProperty(document, "visibilityState", {
      configurable: true,
      value: "visible",
    });
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it("throttles driver GPS location sharing while ONLINE and stops on Go Offline or logout", async () => {
    const user = userEvent.setup();
    let watchCb: PositionCallback | null = null;
    const clearWatchSpy = vi.fn();
    Object.defineProperty(navigator, "geolocation", {
      configurable: true,
      value: {
        watchPosition: vi.fn((cb: PositionCallback) => {
          watchCb = cb;
          return 42;
        }),
        clearWatch: clearWatchSpy,
        getCurrentPosition: vi.fn(),
      },
    });

    const onlineProfile: api.DriverProfile = {
      id: "drv-1",
      userId: "u-drv",
      vehicleType: "BIKE",
      licenseNumber: "MH12-100",
      status: "ONLINE",
      hasLocation: false,
      latitude: null,
      longitude: null,
      lastLocationAt: null,
      availableSince: "2026-12-12T05:00:00Z",
    };

    vi.spyOn(api, "fetchDriverProfile")
      .mockResolvedValueOnce(onlineProfile)
      .mockResolvedValue({ ...onlineProfile, status: "OFFLINE" });
    vi.spyOn(api, "fetchDriverOrders").mockResolvedValue({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
      empty: true,
    });
    const locSpy = vi
      .spyOn(api, "updateDriverLocation")
      .mockResolvedValue({ ...onlineProfile, hasLocation: true, latitude: 18.52, longitude: 73.85 });
    vi.spyOn(api, "updateDriverAvailability").mockResolvedValue({
      ...onlineProfile,
      status: "OFFLINE",
    });

    render(
      <ToastProvider>
        <DriverDashboardPage />
      </ToastProvider>,
    );

    expect(await screen.findByText("Location sharing is on")).toBeInTheDocument();
    expect(watchCb).not.toBeNull();

    // First position ping sends immediately; second rapid ping within 15s is throttled
    await act(async () => {
      watchCb!({ coords: { latitude: 18.52, longitude: 73.85 } } as GeolocationPosition);
      watchCb!({ coords: { latitude: 18.53, longitude: 73.86 } } as GeolocationPosition);
    });
    expect(locSpy).toHaveBeenCalledTimes(1);

    // Going OFFLINE stops location sharing & clears watch
    await user.click(screen.getByRole("button", { name: "Go Offline" }));
    expect(await screen.findByText(/Location sharing is off/i)).toBeInTheDocument();
    expect(clearWatchSpy).toHaveBeenCalledWith(42);

    // Logout clears watch too
    removeToken();
    window.dispatchEvent(new Event("auth-change"));
    expect(clearWatchSpy).toHaveBeenCalled();
  });

  it("shows geolocation permission-denied message and validates manual coordinates", async () => {
    const user = userEvent.setup();
    Object.defineProperty(navigator, "geolocation", {
      configurable: true,
      value: {
        watchPosition: vi.fn((_ok: PositionCallback, err: PositionErrorCallback) => {
          err({
            code: 1,
            message: "Permission denied",
            PERMISSION_DENIED: 1,
            POSITION_UNAVAILABLE: 2,
            TIMEOUT: 3,
          });
          return 7;
        }),
        clearWatch: vi.fn(),
        getCurrentPosition: vi.fn(),
      },
    });

    vi.spyOn(api, "fetchDriverProfile").mockResolvedValue({
      id: "drv-1",
      userId: "u-drv",
      vehicleType: "BIKE",
      licenseNumber: "MH12-100",
      status: "ONLINE",
      hasLocation: false,
      latitude: null,
      longitude: null,
      lastLocationAt: null,
      availableSince: null,
    });
    vi.spyOn(api, "fetchDriverOrders").mockResolvedValue({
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
        <DriverDashboardPage />
      </ToastProvider>,
    );

    expect(await screen.findByText(/Location permission was denied/i)).toBeInTheDocument();

    await user.type(screen.getByLabelText("Latitude"), "999");
    await user.type(screen.getByLabelText("Longitude"), "73.85");
    await user.click(screen.getByRole("button", { name: "Update Location" }));
    expect(await screen.findByText("Latitude must be between -90 and 90.")).toBeInTheDocument();
  });

  it("renders Pickup vs Deliver buttons strictly per job state and pauses 10s polling when hidden", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    Object.defineProperty(navigator, "geolocation", {
      configurable: true,
      value: undefined,
    });
    vi.spyOn(api, "fetchDriverProfile").mockResolvedValue({
      id: "drv-1",
      userId: "u-drv",
      vehicleType: "BIKE",
      licenseNumber: "MH12-100",
      status: "BUSY",
      hasLocation: true,
      latitude: 18.52,
      longitude: 73.85,
      lastLocationAt: "2026-12-12T05:00:00Z",
      availableSince: null,
    });

    const ordersSpy = vi
      .spyOn(api, "fetchDriverOrders")
      .mockImplementation(async (active) => {
        if (active) {
          return {
            content: [
              {
                orderId: "ord-a",
                deliveryStatus: "ASSIGNED",
                orderStatus: "READY",
                restaurantName: "Pizza Paradise",
                restaurantAddress: "123 FC Road",
                customerFirstName: "Asha",
                deliveryAddress: "10 MG Road",
                totalAmountInCents: 49900,
                assignedAt: "2026-12-12T05:05:00Z",
                pickedUpAt: null,
                deliveredAt: null,
              },
              {
                orderId: "ord-p",
                deliveryStatus: "PICKED_UP",
                orderStatus: "OUT_FOR_DELIVERY",
                restaurantName: "Spice House",
                restaurantAddress: "45JM Road",
                customerFirstName: "Rohan",
                deliveryAddress: "22 Baner",
                totalAmountInCents: 35000,
                assignedAt: "2026-12-12T05:05:00Z",
                pickedUpAt: "2026-12-12T05:10:00Z",
                deliveredAt: null,
              },
            ],
            page: 0,
            size: 20,
            totalElements: 2,
            totalPages: 1,
            first: true,
            last: true,
            empty: false,
          };
        }
        return {
          content: [],
          page: 0,
          size: 10,
          totalElements: 0,
          totalPages: 0,
          first: true,
          last: true,
          empty: true,
        };
      });

    render(
      <ToastProvider>
        <DriverDashboardPage />
      </ToastProvider>,
    );

    expect(await screen.findByRole("button", { name: "Mark Picked Up" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Mark Delivered" })).toBeInTheDocument();
    expect(ordersSpy).toHaveBeenCalledTimes(2);

    Object.defineProperty(document, "visibilityState", {
      configurable: true,
      value: "hidden",
    });
    await vi.advanceTimersByTimeAsync(20_000);
    expect(ordersSpy).toHaveBeenCalledTimes(2);
  });

  it("handles 401 on driver page by redirecting to /login", async () => {
    localStorage.clear();
    render(
      <ToastProvider>
        <DriverDashboardPage />
      </ToastProvider>,
    );
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/login"));
  });

  it("handles /partner/restaurant rejected reapply, approved /auth/me role refresh, and inline validation", async () => {
    const user = userEvent.setup();
    vi.spyOn(api, "fetchMe")
      .mockResolvedValueOnce({
        id: "u1",
        email: "cust@test.com",
        fullName: "Asha",
        role: "CUSTOMER",
        status: "ACTIVE",
      })
      .mockResolvedValueOnce({
        id: "u1",
        email: "cust@test.com",
        fullName: "Asha",
        role: "RESTAURANT_OWNER",
        status: "ACTIVE",
      });
    vi.spyOn(api, "fetchOnboardingStatus")
      .mockResolvedValueOnce({
        id: "r1",
        ownerUserId: "u1",
        name: "Bistro One",
        slug: "bistro-one",
        description: null,
        cuisine: "Indian",
        phone: "9999999999",
        addressLine: "1 FC Road",
        latitude: 18.52,
        longitude: 73.85,
        status: "REJECTED",
        paused: false,
        rejectionReason: "Incomplete menu",
        prepTimeMinutes: 25,
        deliveryRadiusMeters: 5000,
        openingHours: [],
      })
      .mockResolvedValueOnce({
        id: "r1",
        ownerUserId: "u1",
        name: "Bistro One",
        slug: "bistro-one",
        description: null,
        cuisine: "Indian",
        phone: "9999999999",
        addressLine: "1 FC Road",
        latitude: 18.52,
        longitude: 73.85,
        status: "ACTIVE",
        paused: false,
        prepTimeMinutes: 25,
        deliveryRadiusMeters: 5000,
        openingHours: [],
      });

    render(
      <ToastProvider>
        <PartnerRestaurantPage />
      </ToastProvider>,
    );

    expect(await screen.findByText(/Reason: Incomplete menu/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Apply Again" }));

    const nameInput = screen.getByLabelText("Restaurant Name");
    await user.clear(nameInput);
    await user.click(screen.getByRole("button", { name: "Submit Application" }));
    expect(await screen.findByText("Restaurant name is required.")).toBeInTheDocument();

    // Refresh role on approved flow
    await user.type(nameInput, "Bistro Two");
    vi.spyOn(api, "onboardRestaurant").mockResolvedValue({
      id: "r1",
      ownerUserId: "u1",
      name: "Bistro Two",
      slug: "bistro-two",
      description: null,
      cuisine: "Indian",
      phone: "9999999999",
      addressLine: "1 FC Road",
      latitude: 18.52,
      longitude: 73.85,
      status: "ACTIVE",
      paused: false,
      prepTimeMinutes: 25,
      deliveryRadiusMeters: 5000,
      openingHours: [],
    });
    await user.click(screen.getByRole("button", { name: "Submit Application" }));
    await user.click(await screen.findByRole("button", { name: "Refresh Role" }));
    expect(await screen.findByRole("link", { name: "Go to Owner Dashboard" })).toBeInTheDocument();
  });

  it("handles /partner/driver validation, pending status, and approved /auth/me refresh", async () => {
    const user = userEvent.setup();
    vi.spyOn(api, "fetchMe")
      .mockResolvedValueOnce({
        id: "u1",
        email: "drv@test.com",
        fullName: "Vikram",
        role: "CUSTOMER",
        status: "ACTIVE",
      })
      .mockResolvedValueOnce({
        id: "u1",
        email: "drv@test.com",
        fullName: "Vikram",
        role: "DRIVER",
        status: "ACTIVE",
      });
    vi.spyOn(api, "fetchDriverOnboardingStatus")
      .mockResolvedValueOnce(null)
      .mockResolvedValueOnce({
        id: "d1",
        userId: "u1",
        vehicleType: "SCOOTER",
        licenseNumber: "MH12-999",
        status: "OFFLINE",
        hasLocation: false,
        latitude: null,
        longitude: null,
        lastLocationAt: null,
        availableSince: null,
      });
    vi.spyOn(api, "onboardDriver").mockResolvedValue({
      id: "d1",
      userId: "u1",
      vehicleType: "SCOOTER",
      licenseNumber: "MH12-999",
      status: "PENDING_APPROVAL",
      hasLocation: false,
      latitude: null,
      longitude: null,
      lastLocationAt: null,
      availableSince: null,
    });

    render(
      <ToastProvider>
        <PartnerDriverPage />
      </ToastProvider>,
    );

    await user.click(await screen.findByRole("button", { name: "Submit Driver Application" }));
    expect(await screen.findByText("License number is required.")).toBeInTheDocument();

    await user.type(screen.getByLabelText("Driver License Number"), "MH12-999");
    await user.click(screen.getByRole("button", { name: "Submit Driver Application" }));
    expect(await screen.findByText("Driver Application Pending")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Refresh Status & Role" }));
    expect(await screen.findByRole("link", { name: "Go to Driver Hub" })).toBeInTheDocument();
  });

  it("paginates driver delivery history and handles Pickup/Deliver actions and API 401", async () => {
    const user = userEvent.setup();
    Object.defineProperty(navigator, "geolocation", {
      configurable: true,
      value: undefined,
    });
    vi.spyOn(api, "fetchDriverProfile").mockResolvedValue({
      id: "drv-1",
      userId: "u-drv",
      vehicleType: "BIKE",
      licenseNumber: "MH12-100",
      status: "BUSY",
      hasLocation: true,
      latitude: 18.52,
      longitude: 73.85,
      lastLocationAt: "2026-12-12T05:00:00Z",
      availableSince: null,
    });
    let orderPickedUp = false;
    const ordersSpy = vi.spyOn(api, "fetchDriverOrders").mockImplementation(async (active, page = 0) => {
      if (active) {
        return {
          content: [
            {
              orderId: "ord-a",
              deliveryStatus: orderPickedUp ? "PICKED_UP" : "ASSIGNED",
              orderStatus: orderPickedUp ? "OUT_FOR_DELIVERY" : "READY",
              restaurantName: "Pizza Paradise",
              restaurantAddress: "123 FC Road",
              customerFirstName: "Asha",
              deliveryAddress: "10 MG Road",
              totalAmountInCents: 49900,
              assignedAt: "2026-12-12T05:05:00Z",
              pickedUpAt: orderPickedUp ? "2026-12-12T05:12:00Z" : null,
              deliveredAt: null,
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
          first: true,
          last: true,
          empty: false,
        };
      }
      return {
        content: [
          {
            orderId: `hist-${page}`,
            deliveryStatus: "DELIVERED",
            orderStatus: "DELIVERED",
            restaurantName: `History Bistro ${page}`,
            restaurantAddress: "12 FC Road",
            customerFirstName: "Kiran",
            deliveryAddress: "15 Koregaon Park",
            totalAmountInCents: 21000,
            assignedAt: "2026-12-12T04:00:00Z",
            pickedUpAt: "2026-12-12T04:10:00Z",
            deliveredAt: "2026-12-12T04:25:00Z",
          },
        ],
        page,
        size: 10,
        totalElements: 20,
        totalPages: 2,
        first: page === 0,
        last: page === 1,
        empty: false,
      };
    });
    const pickupSpy = vi.spyOn(api, "pickupDriverOrder").mockImplementation(async () => {
      orderPickedUp = true;
      return {
        orderId: "ord-a",
        deliveryStatus: "PICKED_UP",
        orderStatus: "OUT_FOR_DELIVERY",
        restaurantName: "Pizza Paradise",
        restaurantAddress: "123 FC Road",
        customerFirstName: "Asha",
        deliveryAddress: "10 MG Road",
        totalAmountInCents: 49900,
        assignedAt: "2026-12-12T05:05:00Z",
        pickedUpAt: "2026-12-12T05:12:00Z",
        deliveredAt: null,
      };
    });

    const view = render(
      <ToastProvider>
        <DriverDashboardPage />
      </ToastProvider>,
    );

    expect(await screen.findByText(/History Bistro 0/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Mark Picked Up" }));
    await waitFor(() => expect(pickupSpy).toHaveBeenCalledWith("ord-a"));
    expect(await screen.findByRole("button", { name: "Mark Delivered" })).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Next" }));
    await waitFor(() => expect(ordersSpy).toHaveBeenCalledWith(false, 1, 10));
    expect(await screen.findByText(/History Bistro 1/)).toBeInTheDocument();
    view.unmount();

    vi.spyOn(api, "fetchDriverProfile").mockRejectedValue(new api.ApiError("Unauthorized", 401));
    render(
      <ToastProvider>
        <DriverDashboardPage />
      </ToastProvider>,
    );
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/login"));
  });

  it("renders SUSPENDED driver status on /partner/driver and handles 401 on partner pages", async () => {
    vi.spyOn(api, "fetchMe").mockResolvedValue({
      id: "u1",
      email: "drv@test.com",
      fullName: "Vikram",
      role: "DRIVER",
      status: "ACTIVE",
    });
    vi.spyOn(api, "fetchDriverOnboardingStatus").mockResolvedValue({
      id: "d1",
      userId: "u1",
      vehicleType: "BIKE",
      licenseNumber: "MH12-999",
      status: "SUSPENDED",
      hasLocation: false,
      latitude: null,
      longitude: null,
      lastLocationAt: null,
      availableSince: null,
    });

    const view = render(
      <ToastProvider>
        <PartnerDriverPage />
      </ToastProvider>,
    );

    expect(await screen.findByText("Driver Profile Suspended")).toBeInTheDocument();
    view.unmount();

    vi.spyOn(api, "fetchMe").mockRejectedValue(new api.ApiError("Unauthorized", 401));
    render(
      <ToastProvider>
        <PartnerRestaurantPage />
      </ToastProvider>,
    );
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/login"));
  });
});
