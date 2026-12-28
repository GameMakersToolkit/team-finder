import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { About } from "../../src/pages/about/About";
import { Post } from "../../src/pages/post/Post";
import { Logout } from "../../src/pages/logout/Logout";
import { ReportBrokenDMsButton } from "../../src/pages/post/components/ReportBrokenDMsButton";
import { AuthContextProvider } from "../../src/api/AuthContext";
import { useUserInfo } from "../../src/api/userInfo";
import { removeEmpty, getDefaultLanguage, getDefaultTimezoneOffset } from "../../src/utils";
import { searchParametersFromQueryString } from "../../src/pages/jamhome/models/SearchParameters";
import { Jam } from "../../src/common/models/jam";
import { PostDTO, Post as PostModel } from "../../src/common/models/post";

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
  start: Date.now() - 60_000,
  end: Date.now() + 86_400_000,
  duration: "48h",
  styles: {
    "support-contact-url": "https://discord.gg/help",
    "support-contact-label": "Ask Support",
    "support-contact-handle": "@Helper",
    "support-disclaimer": "Community supported.",
  },
  bgImageUrl: "https://example.com/bg.png",
  logoLargeUrl: "https://example.com/logo.png",
  logoStackedUrl: "https://example.com/stacked.png",
  faviconUrl: "https://example.com/fav.webp",
};

const samplePostDto: PostDTO = {
  id: "post-42",
  jamId: "example-jam",
  author: "Charlie",
  authorId: "charlie-1",
  portfolioLinks: [],
  description: "Making a rhythm game",
  size: 1,
  skillsPossessed: ["MUSIC"],
  skillsSought: ["CODE"],
  preferredTools: ["GODOT"],
  availability: "FULL_TIME",
  timezoneOffsets: ["0"],
  languages: ["en"],
  isFavourite: false,
  reportCount: 0,
  unableToContactCount: 0,
  createdAt: "2026-01-01 00:00:00",
};

describe("About, Post container, Logout, ReportBrokenDMsButton, and utils", () => {
  beforeEach(() => {
    localStorage.clear();
    document.head.innerHTML = '<link id="favicon" rel="icon" href="/favicon.webp" />';
    window.history.pushState({}, "", "/example-jam/about");
    vi.restoreAllMocks();
  });

  it("renders About page with jam support links and FAQ sections", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ data: sampleJam }),
      })
    );

    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/example-jam/about"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Routes>
              <Route path="/:jamId/about" element={<About />} />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("About the Team Finder")).toBeInTheDocument();
      expect(screen.getByText("Community supported.")).toBeInTheDocument();
      expect(screen.getAllByRole("link", { name: "Ask Support" }).length).toBeGreaterThan(0);
    });
  });

  it("Post container fetches post by route params and renders error display on failure", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation((url: string) => {
        if (url.includes("/jams/example-jam")) {
          return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
        }
        if (url.includes("/posts/post-42")) {
          return Promise.resolve({ ok: true, json: async () => ({ data: samplePostDto }) });
        }
        return Promise.resolve({ ok: false, status: 404, json: async () => ({}) });
      })
    );

    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/example-jam/post-42"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Routes>
              <Route path="/:jamId/:postId" element={<Post />} />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("Making a rhythm game")).toBeInTheDocument();
    });

    const errClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/example-jam/missing"]}>
        <AuthContextProvider>
          <QueryClientProvider client={errClient}>
            <Routes>
              <Route path="/:jamId/:postId" element={<Post />} />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("Post Not Available")).toBeInTheDocument();
    });
  });

  it("ReportBrokenDMsButton survives corrupt localStorage and updates immediately on report", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "jwt-token");
    localStorage.setItem("reported_dms", "{invalid-json");
    window.history.pushState({}, "", "/example-jam/post-42");

    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ data: samplePostDto }),
      })
    );

    const post: PostModel = { ...samplePostDto, createdAt: new Date(samplePostDto.createdAt) };
    const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/example-jam/post-42"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <ReportBrokenDMsButton post={post} />
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    fireEvent.click(screen.getByText("Discord button not working?"));

    await waitFor(() => {
      expect(screen.getByText("Thanks, we'll look into this.")).toBeInTheDocument();
    });
  });

  it("Logout posts Bearer token to /logout and clears stored jam token", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "logout-jwt");
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ data: {} }) });
    vi.stubGlobal("fetch", fetchMock);

    const queryClient = new QueryClient();
    render(
      <MemoryRouter initialEntries={["/logout?redirect=example-jam"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Logout />
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/logout"),
        expect.objectContaining({
          method: "POST",
          headers: { Authorization: "Bearer logout-jwt" },
        })
      );
      expect(localStorage.getItem("team_finder_auth:example-jam")).toBeNull();
    });
  });

  it("useUserInfo does NOT log out the user on transient 500 errors", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "keep-me-jwt");
    window.history.pushState({}, "", "/example-jam");

    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 500,
        json: async () => ({ error: { code: "internal_error", message: "DB busy" } }),
      })
    );

    const Probe = () => {
      const info = useUserInfo();
      return <span data-testid="status">{info.status}</span>;
    };

    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/example-jam"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Probe />
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId("status")).toHaveTextContent("error");
    });
    expect(localStorage.getItem("team_finder_auth:example-jam")).toBe("keep-me-jwt");
  });

  it("utility functions parse query params and strip empty fields cleanly", () => {
    expect(removeEmpty({ a: "hi", b: "", c: [], d: ["x"] })).toEqual({ a: "hi", d: ["x"] });
    expect(getDefaultLanguage().length).toBeGreaterThan(0);
    expect(Number.isNaN(Number(getDefaultTimezoneOffset()))).toBe(false);

    const parsed = searchParametersFromQueryString(
      new URLSearchParams("description=rpg&skillsPossessed=CODE,MUSIC&availability=FULL_TIME&bookmarked=true")
    );
    expect(parsed.description).toBe("rpg");
    expect(parsed.skillsPossessed).toEqual(["CODE", "MUSIC"]);
    expect(parsed.availability).toEqual(["FULL_TIME"]);
  });
});
