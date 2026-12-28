import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { toast } from "react-hot-toast";
import { Header } from "../../src/pages/components/Header";
import Footer from "../../src/pages/components/Footer";
import { JamSpecificContext } from "../../src/common/components/JamSpecificStyling";
import { AuthContextProvider } from "../../src/api/AuthContext";
import { Jam } from "../../src/common/models/jam";

vi.mock("react-hot-toast", () => ({
  toast: Object.assign(vi.fn(), {
    error: vi.fn(),
    success: vi.fn(),
    dismiss: vi.fn(),
  }),
}));

vi.mock("react-svg", () => ({
  ReactSVG: ({ desc }: { desc?: string }) => <span data-testid="svg" aria-label={desc} />,
}));

const sampleJam: Jam = {
  jamId: "example-jam",
  name: "Example Jam",
  status: "VISIBLE",
  start: Date.now() - 10_000,
  end: Date.now() + 100_000,
  duration: "48h",
  styles: {
    "support-contact-url": "https://discord.gg/support",
    "support-contact-label": "Help Desk",
    "footer-primary-label": "Jam Site",
    "footer-primary-url": "https://itch.io/jam/example",
    "footer-secondary-label": "YouTube",
    "footer-secondary-url": "",
    "footer-tertiary-label": "Discord",
    "footer-tertiary-url": "https://discord.gg/example",
  },
  bgImageUrl: "https://example.com/bg.png",
  logoLargeUrl: "https://example.com/logo.png",
  logoStackedUrl: "https://example.com/stacked.png",
  faviconUrl: "https://example.com/fav.webp",
  discordEnabled: true,
  guildInviteLink: "https://discord.gg/invite",
};

function renderWithJam(ui: React.ReactElement, path = "/example-jam") {
  window.history.pushState({}, "", path);
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthContextProvider>
        <QueryClientProvider client={queryClient}>
          <JamSpecificContext.Provider value={sampleJam}>
            {ui}
          </JamSpecificContext.Provider>
        </QueryClientProvider>
      </AuthContextProvider>
    </MemoryRouter>
  );
}

describe("Header", () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
  });

  it("renders navigation links, login button, and prompts login when clicking bookmarks while logged out", () => {
    renderWithJam(<Header isPreview={false} />);

    expect(screen.getByRole("link", { name: "About / How To Use" })).toHaveAttribute(
      "href",
      "/example-jam/about"
    );
    expect(screen.getByRole("link", { name: "Help Desk" })).toHaveAttribute(
      "href",
      "https://discord.gg/support"
    );
    expect(screen.queryByRole("link", { name: "Admin" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Login" })).toBeInTheDocument();
    expect(screen.getByText("Create")).toBeInTheDocument();

    fireEvent.click(document.getElementById("toggle-bookmark-button") as HTMLElement);
    expect(toast).toHaveBeenCalledWith(
      "You must be logged in view your bookmarked posts",
      expect.objectContaining({ id: "favourite-post-view-info" })
    );
  });

  it("shows Admin link, welcome greeting, and Edit post label for logged-in admin with an existing post", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "admin-token");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation((url: string) => {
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
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              id: "post-1",
              jamId: "example-jam",
              author: "AdminAlice",
              authorId: "admin-1",
              portfolioLinks: [],
              description: "My post",
              size: 1,
              skillsPossessed: ["CODE"],
              skillsSought: [],
              preferredTools: [],
              availability: "FULL_TIME",
              timezoneOffsets: ["0"],
              languages: ["en"],
              isFavourite: false,
              reportCount: 0,
              unableToContactCount: 0,
              createdAt: "2026-01-01 00:00:00",
            },
          }),
        });
      })
    );

    renderWithJam(<Header isPreview={false} />);

    await waitFor(() => {
      expect(screen.getByRole("link", { name: "Admin" })).toHaveAttribute(
        "href",
        "/example-jam/admin"
      );
      expect(screen.getByText(/Welcome\s+AdminAlice!/)).toBeInTheDocument();
      expect(screen.getByText("Edit")).toBeInTheDocument();
    });
  });

  it("renders preview mode without login button", () => {
    renderWithJam(<Header isPreview={true} />);
    expect(screen.getByText("Welcome admin!")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Login" })).not.toBeInTheDocument();
  });

  it("clears cached userInfo and switches back to Login button after a 401 session expiry", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "expiring-jwt");
    let failNext = false;
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation((url: string) => {
        if (url.includes("/userinfo")) {
          return Promise.resolve({
            ok: true,
            json: async () => ({
              data: {
                id: "u1",
                username: "Alice",
                avatar: "av",
                isInDiscordServer: true,
                hasContactPermsSet: true,
                isAdmin: false,
              },
            }),
          });
        }
        if (failNext) {
          return Promise.resolve({
            ok: false,
            status: 401,
            json: async () => ({ error: { code: "unauthorized", message: "Expired" } }),
          });
        }
        return Promise.resolve({ ok: false, status: 404, json: async () => ({}) });
      })
    );

    renderWithJam(<Header isPreview={false} />);

    await waitFor(() => {
      expect(screen.getByText(/Welcome\s+Alice!/)).toBeInTheDocument();
    });

    // Simulate another request triggering a 401 -> logout(jamId) clears userInfo cache
    failNext = true;
    // Trigger bookmark filter or re-render after 401 via useAuthActions indirectly by testing 401 on /userinfo refresh
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 401,
        json: async () => ({ error: { code: "unauthorized", message: "Expired" } }),
      })
    );
    // Simulate expired session fetch directly on a fresh mount with pre-populated cache
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    queryClient.setQueryData(["userInfo", "example-jam"], {
      id: "u1",
      username: "Alice",
      avatar: "av",
      isInDiscordServer: true,
      hasContactPermsSet: true,
      isAdmin: false,
    });
    const { unmount } = render(
      <MemoryRouter initialEntries={["/example-jam"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <JamSpecificContext.Provider value={sampleJam}>
              <Header isPreview={false} />
            </JamSpecificContext.Provider>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );
    // Trigger 401 via refetching userInfo
    await queryClient.invalidateQueries({ queryKey: ["userInfo", "example-jam"] });

    await waitFor(() => {
      expect(localStorage.getItem("team_finder_auth:example-jam")).toBeNull();
      expect(screen.getByRole("button", { name: "Login" })).toBeInTheDocument();
    });
    unmount();
  });
});

describe("Footer", () => {
  it("renders only footer links with a configured URL", () => {
    renderWithJam(<Footer />);

    const links = screen.getAllByRole("link");
    expect(links).toHaveLength(2);
    expect(links[0]).toHaveAttribute("href", "https://itch.io/jam/example");
    expect(links[1]).toHaveAttribute("href", "https://discord.gg/example");
    expect(screen.getByAltText("Jam Site")).toBeInTheDocument();
    expect(screen.getByAltText("Discord")).toBeInTheDocument();
    expect(screen.queryByAltText("YouTube")).not.toBeInTheDocument();
  });
});
