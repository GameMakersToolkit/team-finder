import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { toast } from "react-hot-toast";
import { JamAdmin } from "../../src/pages/jamadmin/JamAdmin";
import { AuthContextProvider } from "../../src/api/AuthContext";
import { Jam } from "../../src/common/models/jam";
import { PostDTO } from "../../src/common/models/post";

vi.mock("react-hot-toast", () => ({
  toast: Object.assign(vi.fn(), {
    error: vi.fn(),
    success: vi.fn(),
    dismiss: vi.fn(),
  }),
}));

vi.mock("react-svg", () => ({
  ReactSVG: ({ desc, title }: { desc?: string; title?: string }) => (
    <span data-testid="svg" aria-label={desc ?? title ?? "icon"} />
  ),
}));

const sampleJam: Jam = {
  jamId: "example-jam",
  name: "Example Jam",
  status: "VISIBLE",
  start: Date.now() - 3600_000,
  end: Date.now() + 86_400_000,
  duration: "48h",
  styles: {
    "--theme-primary": "#4A90E2",
    "support-contact-label": "Support",
  },
  bgImageUrl: "https://example.com/bg.png",
  logoLargeUrl: "https://example.com/logo.png",
  logoStackedUrl: "https://example.com/stacked.png",
  faviconUrl: "https://example.com/fav.webp",
  adminInfo: {
    "admin-1": { discordId: "admin-1", username: "AdminAlice" },
  },
  discordEnabled: true,
  guildId: "123",
  channelId: "456",
  guildInviteLink: "https://discord.gg/example",
};

const reportedPost: PostDTO = {
  id: "bad-post-1",
  jamId: "example-jam",
  author: "Spammer",
  authorId: "spammer-99",
  portfolioLinks: [],
  description: "Spam description",
  size: 1,
  skillsPossessed: ["CODE"],
  skillsSought: [],
  preferredTools: [],
  availability: "UNSURE",
  timezoneOffsets: ["0"],
  languages: ["en"],
  isFavourite: false,
  reportCount: 4,
  unableToContactCount: 0,
  createdAt: "2026-01-01 00:00:00",
};

function renderAdmin(path = "/example-jam/admin/overview") {
  window.history.pushState({}, "", path);
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthContextProvider>
        <QueryClientProvider client={queryClient}>
          <Routes>
            <Route path="/" element={<div>Index Landed</div>} />
            <Route path="/:jamId/admin/*" element={<JamAdmin />} />
          </Routes>
        </QueryClientProvider>
      </AuthContextProvider>
    </MemoryRouter>
  );
}

describe("JamAdmin pages", () => {
  beforeEach(() => {
    localStorage.clear();
    document.head.innerHTML = '<link id="favicon" rel="icon" href="/favicon.webp" />';
    vi.clearAllMocks();
  });

  it("shows unauthorized view when user is not logged in or not admin", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ data: sampleJam }),
      })
    );

    renderAdmin("/example-jam/admin/overview");

    await waitFor(() => {
      expect(screen.getByText("You do not have permission to view this page.")).toBeInTheDocument();
    });
  });

  it("renders Overview insights and lets admin soft-delete jam after confirmation", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "admin-jwt");
    vi.spyOn(window, "confirm").mockReturnValue(true);

    const fetchMock = vi.fn().mockImplementation((url: string, init?: RequestInit) => {
      if (url.includes("/jams/example-jam")) {
        return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
      }
      if (url.includes("/userinfo")) {
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              id: "admin-1",
              username: "AdminAlice",
              avatar: "av",
              isInDiscordServer: true,
              hasContactPermsSet: true,
              isAdmin: true,
            },
          }),
        });
      }
      if (url.includes("/posts?jamId=example-jam")) {
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              posts: [reportedPost],
              pagination: { current: 1, total: 1, filteredCount: 1, totalCount: 12 },
            },
          }),
        });
      }
      if (url.includes("/admin/reports")) {
        return Promise.resolve({ ok: true, json: async () => ({ data: [reportedPost] }) });
      }
      if (url.includes("/admin/jam") && init?.method === "DELETE") {
        return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
      }
      return Promise.resolve({ ok: false, status: 404, json: async () => ({}) });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderAdmin("/example-jam/admin/overview");

    await waitFor(() => {
      expect(screen.getByText("Jam Insights")).toBeInTheDocument();
      expect(screen.getByText("12")).toBeInTheDocument();
      expect(screen.getByText("Top report count: 4")).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole("button", { name: "Delete Jam" }));

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/example-jam/admin/jam"),
        expect.objectContaining({ method: "DELETE" })
      );
      expect(screen.getByText("Index Landed")).toBeInTheDocument();
    });
  });

  it("renders Moderation reported posts and supports dismissing and deleting posts", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "admin-jwt");
    vi.spyOn(window, "confirm").mockReturnValue(true);

    const fetchMock = vi.fn().mockImplementation((url: string, init?: RequestInit) => {
      if (url.includes("/jams/example-jam")) {
        return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
      }
      if (url.includes("/userinfo")) {
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              id: "admin-1",
              username: "AdminAlice",
              avatar: "av",
              isInDiscordServer: true,
              hasContactPermsSet: true,
              isAdmin: true,
            },
          }),
        });
      }
      if (url.includes("/admin/reports/clear") && init?.method === "POST") {
        return Promise.resolve({ ok: true, json: async () => ({ data: reportedPost }) });
      }
      if (url.includes("/admin/reports")) {
        return Promise.resolve({ ok: true, json: async () => ({ data: [reportedPost] }) });
      }
      if (url.includes("/admin/post") && init?.method === "DELETE") {
        return Promise.resolve({ ok: true, json: async () => ({ data: reportedPost }) });
      }
      return Promise.resolve({ ok: false, status: 404, json: async () => ({}) });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderAdmin("/example-jam/admin/moderation");

    await waitFor(() => {
      expect(screen.getByText("Spammer")).toBeInTheDocument();
      expect(screen.getByText("Spam description")).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole("button", { name: /Dismiss/i }));

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/example-jam/admin/reports/clear"),
        expect.objectContaining({
          method: "POST",
          body: JSON.stringify({ teamId: "bad-post-1" }),
        })
      );
    });

    fireEvent.click(screen.getByRole("button", { name: /Take Action/i }));
    fireEvent.click(screen.getByText("Delete"));

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/example-jam/admin/post"),
        expect.objectContaining({
          method: "DELETE",
          body: JSON.stringify({ postId: "bad-post-1" }),
        })
      );
    });

    // Delete and Ban must NOT send the admin's raw JWT token in the JSON body
    fireEvent.click(screen.getByText(/Delete\s+and\s+Ban/i));

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/example-jam/admin/user/ban"),
        expect.objectContaining({
          method: "POST",
          body: JSON.stringify({ discordId: "spammer-99" }),
        })
      );
    });
  });

  it("validates start < end in Dashboard before saving", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "admin-jwt");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation((url: string) => {
        if (url.includes("/jams/example-jam")) {
          return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
        }
        if (url.includes("/userinfo")) {
          return Promise.resolve({
            ok: true,
            json: async () => ({
              data: {
                id: "admin-1",
                username: "AdminAlice",
                avatar: "av",
                isInDiscordServer: true,
                hasContactPermsSet: true,
                isAdmin: true,
              },
            }),
          });
        }
        return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
      })
    );

    renderAdmin("/example-jam/admin/dashboard");

    await waitFor(() => {
      expect(screen.getByText("Jam Timing")).toBeInTheDocument();
    });

    const startInput = document.querySelector('input[name="startDateTime"]') as HTMLInputElement;
    const endInput = document.querySelector('input[name="endDateTime"]') as HTMLInputElement;
    fireEvent.change(startInput, { target: { value: "2027-08-10T12:00" } });
    fireEvent.change(endInput, { target: { value: "2027-08-01T12:00" } });

    fireEvent.click(screen.getByRole("button", { name: "Save Changes" }));

    await waitFor(() => {
      expect(toast.error).toHaveBeenCalledWith("Jam end must be after jam start");
    });
  });

  it("renders error view without a refetch loop when /userinfo fails with 500", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "admin-jwt");
    let userInfoCalls = 0;
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation((url: string) => {
        if (url.includes("/userinfo")) {
          userInfoCalls += 1;
          return Promise.resolve({
            ok: false,
            status: 500,
            json: async () => ({ error: { code: "internal_error", message: "Discord outage" } }),
          });
        }
        return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
      })
    );

    renderAdmin("/example-jam/admin/overview");

    await waitFor(() => {
      expect(screen.getByText("Unable to load admin session")).toBeInTheDocument();
    });
    const callsAfterError = userInfoCalls;
    expect(callsAfterError).toBeLessThanOrEqual(2);
    await new Promise((r) => setTimeout(r, 80));
    expect(userInfoCalls).toBe(callsAfterError);
  });
});
