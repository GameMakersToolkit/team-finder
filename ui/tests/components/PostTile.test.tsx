import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { toast } from "react-hot-toast";
import { PostTile, getDescriptionParagraphs } from "../../src/common/components/PostTile";
import { OptionsListDisplay } from "../../src/common/components/OptionsListDisplay";
import { AuthContextProvider } from "../../src/api/AuthContext";
import { Post } from "../../src/common/models/post";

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

const makePost = (overrides: Partial<Post> = {}): Post => ({
  id: "post-1",
  jamId: "example-jam",
  author: "Alice",
  authorId: "user-1",
  portfolioLinks: ["https://github.com/alice"],
  description: "First line\n\nSecond line",
  size: 1,
  skillsPossessed: ["CODE"],
  skillsSought: ["ART_2D", "MUSIC"],
  preferredTools: ["GODOT"],
  availability: "FULL_TIME",
  timezoneOffsets: ["0"],
  languages: ["en"],
  isFavourite: false,
  reportCount: 0,
  unableToContactCount: 0,
  createdAt: new Date("2026-01-01T00:00:00Z"),
  ...overrides,
});

function renderWithProviders(ui: React.ReactElement) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <MemoryRouter initialEntries={["/example-jam"]}>
      <AuthContextProvider>
        <QueryClientProvider client={queryClient}>{ui}</QueryClientProvider>
      </AuthContextProvider>
    </MemoryRouter>
  );
}

describe("getDescriptionParagraphs", () => {
  it("normalizes blank lines, limits to 4 paragraphs, and truncates past 270 chars", () => {
    const multiPara = makePost({
      description: "p1\n\n\np2\np3\np4\np5\np6",
    });
    expect(getDescriptionParagraphs(multiPara)).toEqual(["p1", "p2", "p3", "p4"]);

    const longPost = makePost({ description: "a".repeat(300) });
    const paras = getDescriptionParagraphs(longPost);
    expect(paras).toHaveLength(1);
    expect(paras[0]).toHaveLength(270);
    expect(paras[0].endsWith("...")).toBe(true);
  });
});

describe("OptionsListDisplay", () => {
  it("returns null when empty and sorts options without mutating the input array", () => {
    const { container } = render(
      <OptionsListDisplay optionsToDisplay={[]} totalOptions={[]} label="Skills:" />
    );
    expect(container.firstChild).toBeNull();

    const input = ["Z", "A"];
    render(
      <OptionsListDisplay
        optionsToDisplay={input}
        totalOptions={[
          { value: "A", label: "Alpha" },
          { value: "Z", label: "Zeta" },
        ]}
        label="Skills:"
      />
    );
    expect(input).toEqual(["Z", "A"]);
    const items = screen.getAllByRole("definition");
    expect(items[0]).toHaveTextContent("Alpha");
    expect(items[1]).toHaveTextContent("Zeta");
  });
});

describe("PostTile", () => {
  beforeEach(() => {
    localStorage.clear();
    window.history.pushState({}, "", "/example-jam");
    vi.clearAllMocks();
  });

  it("renders solo and group team size wording, skills, portfolio links, and detail link", () => {
    const { rerender } = renderWithProviders(<PostTile post={makePost({ size: 1 })} />);
    expect(screen.getByText("Alice")).toBeInTheDocument();
    expect(screen.getByText("is looking for members")).toBeInTheDocument();
    expect(screen.getByText("alice")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /See more/i })).toHaveAttribute("href", "/post-1");

    const queryClient = new QueryClient();
    rerender(
      <MemoryRouter initialEntries={["/example-jam"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <PostTile post={makePost({ size: 3 })} />
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );
    expect(screen.getByText("and 2 others are looking for members")).toBeInTheDocument();
  });

  it("shows login prompt toast when bookmark is clicked while logged out", () => {
    renderWithProviders(<PostTile post={makePost()} />);
    const bookmark = document.querySelector('[data-post-id="post-1"]') as HTMLElement;
    fireEvent.click(bookmark);

    expect(toast).toHaveBeenCalledWith(
      "You must be logged in to bookmark a post",
      expect.objectContaining({ id: "favourite-post-info" })
    );
  });

  it("sends POST /favourites when logged-in user bookmarks an unbookmarked post", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "valid-jwt");
    const fetchMock = vi.fn().mockImplementation((url: string) => {
      if (url.includes("/userinfo")) {
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              id: "user-2",
              username: "Bob",
              avatar: "a",
              isInDiscordServer: true,
              hasContactPermsSet: true,
              isAdmin: false,
            },
          }),
        });
      }
      return Promise.resolve({
        ok: true,
        json: async () => ({
          data: { discordId: "user-2", postIds: ["post-1"] },
        }),
      });
    });
    vi.stubGlobal("fetch", fetchMock);

    const post = makePost({ isFavourite: false });
    renderWithProviders(<PostTile post={post} />);

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/example-jam/userinfo"),
        expect.anything()
      );
    });
    // Flush userInfo query resolution so userInfo.isLoading becomes false
    await new Promise((r) => setTimeout(r, 10));

    const bookmark = document.querySelector('[data-post-id="post-1"]') as HTMLElement;
    fireEvent.click(bookmark);

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/favourites"),
        expect.objectContaining({
          method: "POST",
          body: JSON.stringify({ postId: "post-1" }),
        })
      );
    });
    // Verify prop was NOT mutated directly
    expect(post.isFavourite).toBe(false);
  });
});
