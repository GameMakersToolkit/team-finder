import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { toast } from "react-hot-toast";
import { Footer as AdminFooter } from "../../src/pages/jamadmin/components/Footer";
import { Styling as AdminStyling } from "../../src/pages/jamadmin/components/Styling";
import { DropzoneWithPreview } from "../../src/pages/jamadmin/components/DropzoneWithPreview";
import { PreviewPage } from "../../src/pages/jamadmin/components/PreviewPage";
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
    "--theme-background": "#111111",
    "--theme-primary": "#4A90E2",
    "--theme-accent-dark": "#003366",
    "--gradient-start": "#4A90E2",
    "--gradient-end": "#357ABD",
    "--theme-tile-bg": "#222222",
    "--theme-tile-border": "#4A90E2",
    "--skill-color-looking-for": "#E94E77",
    "--skill-color-looking-for-text": "#ffffff",
    "--skill-color-possessed": "#50E3C2",
    "--skill-color-possessed-text": "#222222",
    "--skill-color-engines": "#F5A623",
    "--skill-color-engines-text": "#222222",
    "--skill-color-languages": "#9013FE",
    "--skill-color-languages-text": "#ffffff",
    "--skill-color-timezones": "#417505",
    "--skill-color-timezones-text": "#ffffff",
    "--theme-text": "#FFFFFF",
    "--theme-countdown-base": "#003366",
    "--theme-countdown-border": "#4A90E2",
    "footer-primary-label": "Jam Home",
    "footer-primary-url": "https://itch.io/jam/example",
  },
  bgImageUrl: "https://example.com/bg.png",
  logoLargeUrl: "https://example.com/logo.png",
  logoStackedUrl: "https://example.com/stacked.png",
  faviconUrl: "https://example.com/fav.webp",
};

function renderWithJam(ui: React.ReactElement, path = "/example-jam/admin/footer") {
  window.history.pushState({}, "", path);
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthContextProvider>
        <QueryClientProvider client={queryClient}>
          <Routes>
            <Route
              path="/:jamId/admin/*"
              element={
                <JamSpecificContext.Provider value={sampleJam}>{ui}</JamSpecificContext.Provider>
              }
            />
          </Routes>
        </QueryClientProvider>
      </AuthContextProvider>
    </MemoryRouter>
  );
}

describe("Admin Footer, Styling, DropzoneWithPreview, PreviewPage", () => {
  beforeEach(() => {
    localStorage.clear();
    localStorage.setItem("team_finder_auth:example-jam", "admin-jwt");
    localStorage.setItem("theme_example-jam", JSON.stringify(sampleJam));
    vi.clearAllMocks();
  });

  it("Admin Footer saves updated footer URLs without mutating JamSpecificContext", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ data: sampleJam }),
    });
    vi.stubGlobal("fetch", fetchMock);

    renderWithJam(<AdminFooter />);

    const urlInput = document.querySelector('input[name="footerSecondaryUrl"]') as HTMLInputElement;
    fireEvent.change(urlInput, { target: { value: "https://youtube.com/@example" } });
    fireEvent.click(screen.getByRole("button", { name: "Save Changes" }));

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/jams/example-jam"),
        expect.objectContaining({
          method: "PUT",
          body: expect.stringContaining("https://youtube.com/@example"),
        })
      );
      expect(toast.success).toHaveBeenCalledWith("Footer updated successfully!");
    });
    // Original context object must not have been mutated in place
    expect(sampleJam.styles["footer-secondary-url"]).toBeUndefined();
  });

  it("Admin Styling renders colour controls and saves updated CSS vars", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ data: sampleJam }),
    });
    vi.stubGlobal("fetch", fetchMock);
    const forceRedraw = vi.fn();

    renderWithJam(<AdminStyling forceStylingRedraw={forceRedraw} />, "/example-jam/admin/styling");

    expect(screen.getByText("Common / Site-wide styles")).toBeInTheDocument();
    expect(screen.getByText("Post skills/engines/languages")).toBeInTheDocument();

    const bgColorInput = document.querySelector('input[name="--theme-background"]') as HTMLInputElement;
    fireEvent.change(bgColorInput, { target: { value: "#abcdef" } });
    fireEvent.click(screen.getByRole("button", { name: "Save Changes" }));

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/jams/example-jam"),
        expect.objectContaining({
          method: "PUT",
          body: expect.stringContaining("#abcdef"),
        })
      );
      expect(forceRedraw).toHaveBeenCalled();
    });
  });

  it("Admin Styling builds save payload from live theme context even when localStorage preview cache is empty or stale", async () => {
    // Clear localStorage completely to simulate direct navigation before effect writes cache
    localStorage.clear();
    localStorage.setItem("team_finder_auth:example-jam", "admin-jwt");
    localStorage.setItem(
      "theme_example-jam_preview",
      JSON.stringify({ jamId: "example-jam", status: "HIDDEN", styles: { "footer-primary-label": "STALE" } })
    );

    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ data: sampleJam }),
    });
    vi.stubGlobal("fetch", fetchMock);

    renderWithJam(<AdminStyling forceStylingRedraw={vi.fn()} />, "/example-jam/admin/styling");
    fireEvent.click(screen.getByRole("button", { name: "Save Changes" }));

    await waitFor(() => {
      const putCall = fetchMock.mock.calls.find(([, init]) => init?.method === "PUT");
      expect(putCall).toBeDefined();
      const body = JSON.parse(String(putCall![1].body));
      expect(body.status).toBe("VISIBLE");
      expect(body.styles["footer-primary-label"]).toBe("Jam Home");
      expect(body.styles["footer-primary-url"]).toBe("https://itch.io/jam/example");
    });
  });

  it("DropzoneWithPreview triggers upload callback and revokes object URLs on unmount", () => {
    const createUrl = vi.fn().mockReturnValue("blob:preview-1");
    const revokeUrl = vi.fn();
    vi.stubGlobal("URL", { ...URL, createObjectURL: createUrl, revokeObjectURL: revokeUrl });
    const onUpload = vi.fn();

    const { unmount } = render(
      <DropzoneWithPreview
        label="Logo"
        ctx="logo-large"
        currentImagePreview=""
        onUploadImage={onUpload}
        isUploading={false}
      />
    );

    const fileInput = document.querySelector('input[type="file"]') as HTMLInputElement;
    const file = new File(["png-bytes"], "logo.png", { type: "image/png" });
    fireEvent.change(fileInput, { target: { files: [file] } });

    expect(createUrl).toHaveBeenCalledWith(file);
    expect(onUpload).toHaveBeenCalledWith(file, "logo-large", expect.any(Function));

    unmount();
    expect(revokeUrl).toHaveBeenCalledWith("blob:preview-1");
  });

  it("PreviewPage renders jam intro using cached preview theme", async () => {
    const queryClient = new QueryClient();
    render(
      <MemoryRouter initialEntries={["/example-jam/admin/styling/preview-page"]}>
        <AuthContextProvider>
          <QueryClientProvider client={queryClient}>
            <Routes>
              <Route path="/:jamId/admin/styling/preview-page" element={<PreviewPage />} />
            </Routes>
          </QueryClientProvider>
        </AuthContextProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText("Welcome to the Example Jam Team Finder!")).toBeInTheDocument();
    });
  });
});
