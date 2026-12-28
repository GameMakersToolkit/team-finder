import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { toast } from "react-hot-toast";
import { PostBody } from "../../src/pages/post/Post";
import { JamSpecificContext } from "../../src/common/components/JamSpecificStyling";
import { AuthContextProvider } from "../../src/api/AuthContext";
import { Jam } from "../../src/common/models/jam";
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

const sampleJam: Jam = {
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
};

const makePost = (overrides: Partial<Post> = {}): Post => ({
  id: "post-1",
  jamId: "example-jam",
  author: "Alice",
  authorId: "author-123",
  portfolioLinks: ["https://github.com/alice"],
  description: "Hello<script>alert('x')</script> world\nLine two",
  size: 2,
  skillsPossessed: ["CODE"],
  skillsSought: ["MUSIC"],
  preferredTools: ["UNITY"],
  availability: "FULL_TIME",
  timezoneOffsets: ["0"],
  languages: ["en"],
  isFavourite: false,
  reportCount: 0,
  unableToContactCount: 0,
  createdAt: new Date("2026-01-01T00:00:00Z"),
  ...overrides,
});

function renderPostBody(post: Post) {
  window.history.pushState({}, "", "/example-jam/post-1");
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <MemoryRouter initialEntries={["/example-jam/post-1"]}>
      <AuthContextProvider>
        <QueryClientProvider client={queryClient}>
          <JamSpecificContext.Provider value={sampleJam}>
            <PostBody post={post} />
          </JamSpecificContext.Provider>
        </QueryClientProvider>
      </AuthContextProvider>
    </MemoryRouter>
  );
}

describe("PostBody page behaviour", () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
  });

  it("sanitizes description HTML and shows login CTA when logged out", () => {
    renderPostBody(makePost());

    expect(screen.getByText("Hello world")).toBeInTheDocument();
    expect(screen.getByText("Line two")).toBeInTheDocument();
    expect(screen.queryByText(/alert/)).not.toBeInTheDocument();
    expect(screen.getByText(/Message Alice on Discord/i)).toBeInTheDocument();
    expect(screen.getByText(/Log in to continue/i)).toBeInTheDocument();
    expect(screen.getByText(/Log in to report posts/i)).toBeInTheDocument();
  });

  it("shows JoinDiscordButton when logged-in user is not in the jam Discord server", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "jwt-token");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({
          data: {
            id: "viewer-1",
            username: "Viewer",
            avatar: "av",
            isInDiscordServer: false,
            hasContactPermsSet: true,
            isAdmin: false,
          },
        }),
      })
    );

    renderPostBody(makePost());

    await waitFor(() => {
      const joinLink = screen.getByRole("link", {
        name: /Join the Example Jam community Discord server/i,
      });
      expect(joinLink).toHaveAttribute("href", "https://discord.gg/example");
    });
  });

  it("shows direct DM link, ping bot action, and report actions when user is in server", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "jwt-token");
    const fetchMock = vi.fn().mockImplementation((url: string) => {
      if (url.includes("/userinfo")) {
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              id: "viewer-1",
              username: "Viewer",
              avatar: "av",
              isInDiscordServer: true,
              hasContactPermsSet: true,
              isAdmin: false,
            },
          }),
        });
      }
      return Promise.resolve({
        ok: true,
        json: async () => ({ data: { message: "ok" } }),
      });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderPostBody(makePost());

    await waitFor(() => {
      expect(screen.getByRole("link", { name: /Message Alice on Discord/i })).toHaveAttribute(
        "href",
        "https://discord.com/users/author-123"
      );
      expect(screen.getByText("Ping them on Discord")).toBeInTheDocument();
    });

    // Trigger bot ping
    fireEvent.click(screen.getByText("Ping them on Discord"));
    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/example-jam/bot/dm"),
        expect.objectContaining({
          method: "POST",
          body: JSON.stringify({ recipientId: "author-123" }),
        })
      );
    });

    // Trigger post report
    fireEvent.click(screen.getByText(/Report post/i));
    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/posts/report"),
        expect.objectContaining({
          method: "POST",
          body: JSON.stringify({ id: "post-1" }),
        })
      );
      expect(toast).toHaveBeenCalledWith("Thanks for reporting");
    });

    // Trigger broken DMs report
    fireEvent.click(screen.getByText("Discord button not working?"));
    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/posts/report-unable-to-contact"),
        expect.objectContaining({
          method: "POST",
          body: JSON.stringify({ id: "post-1" }),
        })
      );
      expect(toast).toHaveBeenCalledWith("Thanks for letting us know!");
    });
  });

  it("hides direct DM button and shows fallback ping message when unableToContactCount >= 5", async () => {
    localStorage.setItem("team_finder_auth:example-jam", "jwt-token");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({
          data: {
            id: "viewer-1",
            username: "Viewer",
            avatar: "av",
            isInDiscordServer: true,
            hasContactPermsSet: true,
            isAdmin: false,
          },
        }),
      })
    );

    renderPostBody(makePost({ unableToContactCount: 5 }));

    await waitFor(() => {
      expect(screen.getByText("This post's author cannot receive direct messages")).toBeInTheDocument();
      expect(screen.queryByRole("link", { name: /Message Alice on Discord/i })).not.toBeInTheDocument();
    });
  });
});
