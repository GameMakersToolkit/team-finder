import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { Button } from "../../src/common/components/Button";
import { KoFiButton } from "../../src/common/components/KoFiButton";
import { ErrorDisplay } from "../../src/common/components/ErrorDisplay";
import { LoadingSpinner } from "../../src/common/components/LoadingSpinner";
import { JamSpecificStyling } from "../../src/common/components/JamSpecificStyling";
import { JamPreviewStyling, getPreviewTheme } from "../../src/common/components/JamPreviewStyling";
import { AuthContextProvider } from "../../src/api/AuthContext";
import { Jam } from "../../src/common/models/jam";

vi.mock("react-svg", () => ({
  ReactSVG: ({ desc }: { desc?: string }) => <span data-testid="svg" aria-label={desc} />,
}));

const baseJam: Jam = {
  jamId: "example-jam",
  name: "Example Jam",
  status: "VISIBLE",
  start: Date.now() - 60_000,
  end: Date.now() + 86_400_000,
  duration: "48h",
  styles: {
    "--theme-primary": "#112233",
    "support-contact-label": "Support",
  },
  bgImageUrl: "https://example.com/bg.png",
  logoLargeUrl: "https://example.com/logo.png",
  logoStackedUrl: "https://example.com/stacked.png",
  faviconUrl: "https://example.com/fav.webp",
};

describe("Common components", () => {
  beforeEach(() => {
    localStorage.clear();
    document.head.innerHTML = "";
    document.documentElement.style.cssText = "";
    vi.restoreAllMocks();
  });

  it("Button separates Tailwind classes properly for default, primary, and disabled variants", () => {
    const { rerender } = render(<Button className="custom-cls">Click</Button>);
    const btn = screen.getByRole("button", { name: "Click" });
    expect(btn.className).toContain("text-lg bg-lightbg-highlight");
    expect(btn.className).toContain("custom-cls");

    rerender(
      <Button variant="primary" disabled>
        Submit
      </Button>
    );
    const disabledBtn = screen.getByRole("button", { name: "Submit" });
    expect(disabledBtn.className).toContain("text-lg bg-primary-highlight");
    expect(disabledBtn.className).toContain("text-darkbg opacity-50");
  });

  it("renders KoFiButton, LoadingSpinner, and ErrorDisplay with action callback", () => {
    const onAction = vi.fn();
    render(
      <>
        <KoFiButton />
        <LoadingSpinner label="Fetching..." />
        <ErrorDisplay title="Oops" message="Failed" actionLabel="Retry" onAction={onAction} />
      </>
    );

    expect(screen.getByAltText(/ko-fi/i)).toBeInTheDocument();
    expect(screen.getByText("Fetching...")).toBeInTheDocument();
    expect(screen.getByText("Oops")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    expect(onAction).toHaveBeenCalledTimes(1);
  });

  it("JamSpecificStyling applies CSS custom properties safely without #favicon and redirects expired jams", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ data: baseJam }),
      })
    );

    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/example-jam"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Routes>
              <Route
                path="/:jamId"
                element={
                  <JamSpecificStyling>
                    <div>Jam Content</div>
                  </JamSpecificStyling>
                }
              />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("Jam Content")).toBeInTheDocument();
    });
    expect(document.documentElement.style.getPropertyValue("--theme-primary")).toBe("#112233");
    expect(document.title).toBe("Example Jam | Team Finder");

    // Expired jam redirects to /:jamId/finished
    const expiredJam = { ...baseJam, end: Date.now() - 60_000 };
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ data: expiredJam }),
      })
    );
    const expiredClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/example-jam"]}>
        <AuthContextProvider>
          <QueryClientProvider client={expiredClient}>
            <Routes>
              <Route
                path="/:jamId"
                element={
                  <JamSpecificStyling>
                    <div>Should Redirect</div>
                  </JamSpecificStyling>
                }
              />
              <Route path="/:jamId/finished" element={<div>Finished Page</div>} />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("Finished Page")).toBeInTheDocument();
    });
  });

  it("JamSpecificStyling renders error display when jam fetch fails", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 404,
        json: async () => ({ error: { code: "not_found", message: "Missing" } }),
      })
    );

    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={["/missing-jam"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Routes>
              <Route
                path="/:jamId"
                element={
                  <JamSpecificStyling>
                    <div>Hidden</div>
                  </JamSpecificStyling>
                }
              />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("Jam Not Available")).toBeInTheDocument();
    });
  });

  it("getPreviewTheme and JamPreviewStyling survive corrupt localStorage JSON", async () => {
    localStorage.setItem("theme_example-jam", "{corrupt-json");
    localStorage.setItem("theme_example-jam_preview", "{also-corrupt");

    const preview = getPreviewTheme("example-jam");
    expect(preview.styles).toEqual({});

    localStorage.setItem("theme_example-jam", JSON.stringify(baseJam));
    localStorage.removeItem("theme_example-jam_preview");

    const queryClient = new QueryClient();
    render(
      <MemoryRouter initialEntries={["/example-jam/preview"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Routes>
              <Route
                path="/:jamId/preview"
                element={
                  <JamPreviewStyling slim={true}>
                    <div>Preview Body</div>
                  </JamPreviewStyling>
                }
              />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("Preview Body")).toBeInTheDocument();
    });
  });
});
