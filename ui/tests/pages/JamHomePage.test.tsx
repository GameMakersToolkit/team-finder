import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { JamHome } from "../../src/pages/jamhome/JamHome";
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
  start: Date.now() - 60_000,
  end: Date.now() + 86_400_000,
  duration: "48h",
  styles: {
    "--theme-primary": "#4A90E2",
    "--theme-text": "#ffffff",
  },
  bgImageUrl: "https://example.com/bg.png",
  logoLargeUrl: "https://example.com/logo.png",
  logoStackedUrl: "https://example.com/stacked.png",
  faviconUrl: "https://example.com/fav.webp",
  discordEnabled: true,
};

const samplePost: PostDTO = {
  id: "post-1",
  jamId: "example-jam",
  author: "Alice",
  authorId: "user-1",
  portfolioLinks: [],
  description: "Looking for pixel artists for a cozy RPG",
  size: 2,
  skillsPossessed: ["CODE"],
  skillsSought: ["ART_2D"],
  preferredTools: ["GODOT"],
  availability: "FULL_TIME",
  timezoneOffsets: ["0"],
  languages: ["en"],
  isFavourite: false,
  reportCount: 0,
  unableToContactCount: 0,
  createdAt: "2026-01-01 00:00:00",
};

function renderJamHome(initialUrl = "/example-jam") {
  window.history.pushState({}, "", initialUrl);
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <MemoryRouter initialEntries={[initialUrl]}>
      <AuthContextProvider>
        <QueryClientProvider client={queryClient}>
          <Routes>
            <Route path="/:jamId" element={<JamHome />} />
          </Routes>
        </QueryClientProvider>
      </AuthContextProvider>
    </MemoryRouter>
  );
}

describe("JamHome page", () => {
  beforeEach(() => {
    localStorage.clear();
    document.head.innerHTML = '<link id="favicon" rel="icon" href="/favicon.webp" />';
    vi.restoreAllMocks();
  });

  it("loads posts, shows result counts, toggles advanced filters, and navigates pagination", async () => {
    const fetchMock = vi.fn().mockImplementation((url: string) => {
      if (url.includes("/jams/example-jam")) {
        return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
      }
      if (url.includes("/posts?")) {
        const isPage2 = url.includes("page=2");
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              posts: [
                {
                  ...samplePost,
                  id: isPage2 ? "post-2" : "post-1",
                  author: isPage2 ? "Bob" : "Alice",
                },
              ],
              pagination: {
                current: isPage2 ? 2 : 1,
                total: 2,
                filteredCount: 1,
                totalCount: 5,
              },
            },
          }),
        });
      }
      return Promise.resolve({ ok: false, status: 404, json: async () => ({}) });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderJamHome("/example-jam");

    await waitFor(() => {
      expect(screen.getByText("Alice")).toBeInTheDocument();
      expect(screen.getByText("Results: 1 (Total: 5)")).toBeInTheDocument();
    });

    // Toggle advanced search options
    const moreOptionsBtn = document.getElementById("advanced-options-button") as HTMLElement;
    fireEvent.click(moreOptionsBtn);
    expect(screen.getByText("Availability")).toBeInTheDocument();

    const fullTimeCheckbox = screen.getByRole("checkbox", { name: "8 hours per day" });
    fireEvent.click(fullTimeCheckbox);
    expect(fullTimeCheckbox).toHaveAttribute("aria-checked", "true");

    // Enter keywords and verify search param triggers refetch
    const keywordsInput = screen.getByLabelText("Keywords");
    fireEvent.change(keywordsInput, { target: { value: "cozy" } });

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("description=cozy"),
        expect.anything()
      );
    });

    // Clear search resets keywords
    fireEvent.click(document.getElementById("clear-search-button") as HTMLElement);
    expect((keywordsInput as HTMLInputElement).value).toBe("");

    // Pagination next page
    const page2Buttons = screen.getAllByRole("button", { name: /Page 2/i });
    fireEvent.click(page2Buttons[0]);

    await waitFor(() => {
      expect(screen.getByText("Bob")).toBeInTheDocument();
    });
  });

  it("shows empty bookmarked message when viewing bookmarks with no matches", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation((url: string) => {
        if (url.includes("/jams/example-jam")) {
          return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
        }
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              posts: [],
              pagination: { current: 1, total: 1, filteredCount: 0, totalCount: 0 },
            },
          }),
        });
      })
    );

    renderJamHome("/example-jam?bookmarked=true");

    await waitFor(() => {
      expect(screen.getByText("No bookmarked posts available.")).toBeInTheDocument();
    });
  });

  it("preserves deep-linked ?page=2 query parameter on initial load without resetting to page 1", async () => {
    const fetchMock = vi.fn().mockImplementation((url: string) => {
      if (url.includes("/jams/example-jam")) {
        return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
      }
      if (url.includes("/posts?")) {
        const isPage2 = url.includes("page=2");
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              posts: [
                {
                  ...samplePost,
                  id: isPage2 ? "post-2" : "post-1",
                  author: isPage2 ? "PageTwoAuthor" : "PageOneAuthor",
                },
              ],
              pagination: { current: isPage2 ? 2 : 1, total: 2, filteredCount: 2, totalCount: 2 },
            },
          }),
        });
      }
      return Promise.resolve({ ok: false, status: 404, json: async () => ({}) });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderJamHome("/example-jam?page=2");

    await waitFor(() => {
      expect(screen.getByText("PageTwoAuthor")).toBeInTheDocument();
    });
    await new Promise((resolve) => setTimeout(resolve, 100));
    expect(screen.getByText("PageTwoAuthor")).toBeInTheDocument();
    expect(screen.queryByText("PageOneAuthor")).not.toBeInTheDocument();
  });
});
