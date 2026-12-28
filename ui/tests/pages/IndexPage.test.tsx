import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { Index } from "../../src/pages/index/Index";
import { AuthContextProvider } from "../../src/api/AuthContext";
import { Jam } from "../../src/common/models/jam";

const makeJam = (overrides: Partial<Jam>): Jam => ({
  jamId: "jam-1",
  name: "Jam One",
  status: "VISIBLE",
  start: Date.now() - 60_000,
  end: Date.now() + 60_000,
  duration: "48h",
  styles: {
    "--gradient-start": "#111111",
    "--gradient-end": "#222222",
  },
  bgImageUrl: "https://example.com/bg.png",
  logoLargeUrl: "https://example.com/logo.png",
  logoStackedUrl: "https://example.com/stacked.png",
  faviconUrl: "https://example.com/fav.webp",
  ...overrides,
});

describe("Index page", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    window.history.pushState({}, "", "/");
  });

  it("categorizes active, upcoming, and example jams while hiding finished jams", async () => {
    const now = Date.now();
    const jams: Jam[] = [
      makeJam({ jamId: "active-jam", name: "Active Jam", start: now - 3600_000, end: now + 3600_000 }),
      makeJam({ jamId: "future-jam", name: "Future Jam", start: now + 3600_000, end: now + 7200_000 }),
      makeJam({ jamId: "finished-jam", name: "Finished Jam", start: now - 7200_000, end: now - 3600_000 }),
      makeJam({ jamId: "example-jam", name: "Example Jam", start: now - 3600_000, end: now + 3600_000 }),
    ];

    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ data: jams }),
      })
    );

    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });

    render(
      <MemoryRouter initialEntries={["/"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Index />
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    expect(screen.getByText("Loading jams...")).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText("Active Jam")).toBeInTheDocument();
      expect(screen.getByText("Future Jam")).toBeInTheDocument();
      expect(screen.getByText("Example Jam")).toBeInTheDocument();
      expect(screen.queryByText("Finished Jam")).not.toBeInTheDocument();
    });

    expect(screen.getByText("Active Jam").closest("a")).toHaveAttribute("href", "/active-jam");
    expect(screen.getByText("Future Jam").closest("a")).toHaveAttribute("href", "/future-jam");
    expect(screen.getByText("Not Sure Where To Start?")).toBeInTheDocument();
  });

  it("shows empty messages when there are no active or upcoming jams", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ data: [] }),
      })
    );

    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });

    render(
      <MemoryRouter initialEntries={["/"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Index />
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("No active jams at the moment.")).toBeInTheDocument();
      expect(screen.getByText("No upcoming jams at the moment.")).toBeInTheDocument();
    });
  });
});
