import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import Home from "@/app/page";
import * as api from "@/lib/api";

describe("Home search and empty-state flows", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("loads default Pune restaurants and filters by search and cuisine", async () => {
    const user = userEvent.setup();
    const fetchSpy = vi
      .spyOn(api, "fetchRestaurants")
      .mockResolvedValueOnce([
        {
          id: "r1",
          name: "Pizza Paradise",
          addressLine: "123 FC Road, Pune",
          cuisine: "Italian",
          prepTimeMinutes: 25,
          distanceMeters: 420,
        },
      ])
      .mockResolvedValueOnce([
        {
          id: "r1",
          name: "Pizza Paradise",
          addressLine: "123 FC Road, Pune",
          cuisine: "Italian",
          prepTimeMinutes: 25,
          distanceMeters: 420,
        },
      ]);

    render(<Home />);

    expect(await screen.findByText("Pizza Paradise")).toBeInTheDocument();
    expect(screen.getByText("420 m away")).toBeInTheDocument();

    await user.type(screen.getByLabelText("Search restaurants"), "Pizza");
    await user.type(screen.getByLabelText("Cuisine"), "Italian");
    await user.click(screen.getByRole("button", { name: "Search" }));

    await waitFor(() => expect(fetchSpy).toHaveBeenCalledTimes(2));
    expect(fetchSpy).toHaveBeenLastCalledWith({
      lat: 18.5204,
      lng: 73.8567,
      radiusMeters: 10000,
      q: "Pizza",
      cuisine: "Italian",
    });
  });

  it("offers Show all restaurants when nearby search is empty and handles geolocation denial", async () => {
    const user = userEvent.setup();
    Object.defineProperty(navigator, "geolocation", {
      configurable: true,
      value: {
        getCurrentPosition: (_ok: PositionCallback, err: PositionErrorCallback) =>
          err({
            code: 1,
            message: "User denied",
            PERMISSION_DENIED: 1,
            POSITION_UNAVAILABLE: 2,
            TIMEOUT: 3,
          }),
      },
    });

    const fetchSpy = vi
      .spyOn(api, "fetchRestaurants")
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([
        {
          id: "r2",
          name: "Distant Dhaba",
          addressLine: "Baner, Pune",
          cuisine: "Indian",
          prepTimeMinutes: 30,
          distanceMeters: null,
        },
      ]);

    render(<Home />);

    expect(await screen.findByText("No restaurants found")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Use my location" }));
    expect(
      await screen.findByText(/Location permission was denied/),
    ).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Show all restaurants" }));
    expect(await screen.findByText("Distant Dhaba")).toBeInTheDocument();
    expect(fetchSpy).toHaveBeenLastCalledWith({ q: "", cuisine: "" });
  });
});
