import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { Onboarding } from "../../src/pages/jamhome/components/Onboarding";
import { SiteIntro } from "../../src/pages/jamhome/components/SiteIntro";
import { Countdown } from "../../src/pages/jamhome/components/Countdown";
import { Callback } from "../../src/pages/callback/Callback";
import { AfterJam } from "../../src/pages/afterjam/AfterJam";
import { JamSpecificContext } from "../../src/common/components/JamSpecificStyling";
import { AuthContextProvider } from "../../src/api/AuthContext";
import { Jam } from "../../src/common/models/jam";

const makeJam = (overrides: Partial<Jam> = {}): Jam => ({
  jamId: "example-jam",
  name: "Example Jam",
  status: "VISIBLE",
  start: Date.now() - 60_000,
  end: Date.now() + 86_400_000,
  duration: "48h",
  styles: {},
  bgImageUrl: "https://example.com/bg.png",
  logoLargeUrl: "https://example.com/logo.png",
  logoStackedUrl: "https://example.com/stacked.png",
  faviconUrl: "https://example.com/fav.webp",
  discordEnabled: true,
  guildInviteLink: "https://discord.gg/example",
  ...overrides,
});

describe("Onboarding, SiteIntro, Countdown, Callback, AfterJam", () => {
  beforeEach(() => {
    localStorage.clear();
    document.head.innerHTML = '<link id="favicon" rel="icon" href="/favicon.webp" />';
    window.history.pushState({}, "", "/example-jam");
    vi.restoreAllMocks();
  });

  it("shows dismissible login banner in Onboarding when logged out and persists dismissal", () => {
    const queryClient = new QueryClient();
    render(
      <MemoryRouter initialEntries={["/example-jam"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <JamSpecificContext.Provider value={makeJam()}>
              <Onboarding />
            </JamSpecificContext.Provider>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    expect(screen.getByText(/to message posters, create a post/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button"));
    expect(localStorage.getItem("login_popup_dismissed:example-jam")).toBe("true");
    expect(screen.queryByText(/to message posters/i)).not.toBeInTheDocument();
  });

  it("shows Discord join prompt in Onboarding when logged in but not in server", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "jwt-token");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({
          data: {
            id: "u1",
            username: "Alice",
            avatar: "av",
            isInDiscordServer: false,
            hasContactPermsSet: true,
            isAdmin: false,
          },
        }),
      })
    );

    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/example-jam"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <JamSpecificContext.Provider value={makeJam()}>
              <Onboarding />
            </JamSpecificContext.Provider>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText(/You need to be in the Example Jam Discord server/i)).toBeInTheDocument();
      expect(screen.getByRole("link", { name: "click here to join!" })).toHaveAttribute(
        "href",
        "https://discord.gg/example"
      );
    });
  });

  it("renders SiteIntro pre-jam countdown and Countdown units", () => {
    const futureStart = Date.now() + 2 * 24 * 60 * 60 * 1000 + 3600_000;
    const jam = makeJam({
      styles: {
        "jam-start-timestamp": String(futureStart),
      },
    });

    const { unmount } = render(
      <JamSpecificContext.Provider value={jam}>
        <SiteIntro />
      </JamSpecificContext.Provider>
    );

    expect(screen.getByText("Welcome to the Example Jam Team Finder!")).toBeInTheDocument();
    expect(screen.getByText("The jam starts in:")).toBeInTheDocument();
    expect(screen.getByText("days")).toBeInTheDocument();
    unmount();

    const { rerender } = render(
      <Countdown countdownTarget={new Date(Date.now() + 5_000)} label="Ends in" />
    );
    expect(screen.getByText("Ends in:")).toBeInTheDocument();
    expect(screen.getByText("seconds")).toBeInTheDocument();
    rerender(<Countdown countdownTarget={new Date(Date.now() + 5_000)} label="Ends in" />);
  });

  it("Callback stores token and redirects to jam home, or shows error when missing token", async () => {
    const queryClient = new QueryClient();
    window.history.pushState({}, "", "/example-jam/login/authorized");

    render(
      <MemoryRouter initialEntries={["/example-jam/login/authorized?token=secret-jwt"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Routes>
              <Route path="/:jamId/login/authorized" element={<Callback />} />
              <Route path="/:jamId" element={<div>Jam Home Landed</div>} />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(localStorage.getItem("team_finder_auth:example-jam")).toBe("secret-jwt");
      expect(screen.getByText("Jam Home Landed")).toBeInTheDocument();
    });

    render(
      <MemoryRouter initialEntries={["/example-jam/login/authorized"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Routes>
              <Route path="/:jamId/login/authorized" element={<Callback />} />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    expect(screen.getByText(/Error: Couldn't log in/i)).toBeInTheDocument();
  });

  it("AfterJam renders post-jam thank you message for finished jam", async () => {
    const endedJam = makeJam({
      start: new Date("2025-07-01T00:00:00Z").getTime(),
      end: new Date("2025-07-05T00:00:00Z").getTime(),
    });
    window.history.pushState({}, "", "/example-jam/finished");

    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ data: endedJam }),
      })
    );

    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/example-jam/finished"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Routes>
              <Route path="/:jamId/finished" element={<AfterJam />} />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("Thanks for using the Team Finder!")).toBeInTheDocument();
      expect(screen.getByText(/The Team Finder will return in 2026/i)).toBeInTheDocument();
    });
  });
});
