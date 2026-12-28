import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { toast } from "react-hot-toast";
import { MyPostWrapper } from "../../src/pages/mypost/MyPostWrapper";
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
  styles: {},
  bgImageUrl: "https://example.com/bg.png",
  logoLargeUrl: "https://example.com/logo.png",
  logoStackedUrl: "https://example.com/stacked.png",
  faviconUrl: "https://example.com/fav.webp",
};

const existingPost: PostDTO = {
  id: "my-post-1",
  jamId: "example-jam",
  author: "Alice",
  authorId: "user-1",
  portfolioLinks: ["https://github.com/alice"],
  description: "Existing team post",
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

function renderMyPost() {
  window.history.pushState({}, "", "/example-jam/my-post");
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <MemoryRouter initialEntries={["/example-jam/my-post"]}>
      <AuthContextProvider>
        <QueryClientProvider client={queryClient}>
          <Routes>
            <Route path="/:jamId/my-post" element={<MyPostWrapper />} />
          </Routes>
        </QueryClientProvider>
      </AuthContextProvider>
    </MemoryRouter>
  );
}

describe("MyPostWrapper page", () => {
  beforeEach(() => {
    localStorage.clear();
    localStorage.setItem("team_finder_auth:example-jam", "jwt-token");
    document.head.innerHTML = '<link id="favicon" rel="icon" href="/favicon.webp" />';
    vi.clearAllMocks();
  });

  it("renders create mode when user has no post and validates required description and skills", async () => {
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
                id: "user-1",
                username: "Alice",
                avatar: "av",
                isInDiscordServer: true,
                hasContactPermsSet: true,
                isAdmin: false,
              },
            }),
          });
        }
        if (url.includes("/posts/mine")) {
          return Promise.resolve({ ok: false, status: 404, json: async () => ({}) });
        }
        return Promise.resolve({ ok: true, json: async () => ({ data: existingPost }) });
      })
    );

    renderMyPost();

    await waitFor(() => {
      expect(screen.getByRole("button", { name: "Create Post" })).toBeInTheDocument();
    });

    expect(screen.queryByRole("button", { name: "Delete Post" })).not.toBeInTheDocument();

    // Submit blank form triggers validation toasts
    fireEvent.click(screen.getByRole("button", { name: "Create Post" }));

    await waitFor(() => {
      expect(toast.error).toHaveBeenCalledWith("A description is required");
      expect(toast.error).toHaveBeenCalledWith(
        "Please add some skills you have and/or are looking for"
      );
    });

    // Toggle advanced options
    fireEvent.click(document.getElementById("advanced-options-button") as HTMLElement);
    expect(screen.getByText("Availability")).toBeInTheDocument();
  });

  it("renders edit mode when post exists, submits PUT /posts/mine, and allows DELETE", async () => {
    const fetchMock = vi.fn().mockImplementation((url: string, init?: RequestInit) => {
      if (url.includes("/jams/example-jam")) {
        return Promise.resolve({ ok: true, json: async () => ({ data: sampleJam }) });
      }
      if (url.includes("/userinfo")) {
        return Promise.resolve({
          ok: true,
          json: async () => ({
            data: {
              id: "user-1",
              username: "Alice",
              avatar: "av",
              isInDiscordServer: true,
              hasContactPermsSet: true,
              isAdmin: false,
            },
          }),
        });
      }
      if (url.includes("/posts/mine") && init?.method === "PUT") {
        return Promise.resolve({ ok: true, json: async () => ({ data: existingPost }) });
      }
      if (url.includes("/posts/mine") && init?.method === "DELETE") {
        return Promise.resolve({
          ok: true,
          json: async () => ({ data: { message: "Post deleted" } }),
        });
      }
      if (url.includes("/posts/mine")) {
        return Promise.resolve({ ok: true, json: async () => ({ data: existingPost }) });
      }
      return Promise.resolve({ ok: false, status: 404, json: async () => ({}) });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderMyPost();

    await waitFor(() => {
      expect(screen.getByRole("heading", { name: "Edit Your Post" })).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "Update Post" })).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "Delete Post" })).toBeInTheDocument();
    });

    const textarea = document.querySelector('textarea[name="description"]') as HTMLTextAreaElement;
    expect(textarea.value).toBe("Existing team post");
    fireEvent.change(textarea, { target: { value: "Updated team description" } });

    fireEvent.click(screen.getByRole("button", { name: "Update Post" }));

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/posts/mine?jamId=example-jam"),
        expect.objectContaining({
          method: "PUT",
          body: expect.stringContaining("Updated team description"),
        })
      );
      expect(toast.success).toHaveBeenCalledWith("Post updated successfully!");
    });

    fireEvent.click(screen.getByRole("button", { name: "Delete Post" }));

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/posts/mine?jamId=example-jam"),
        expect.objectContaining({
          method: "DELETE",
        })
      );
      expect(toast.success).toHaveBeenCalledWith("Post deleted successfully!");
    });
  });
});
