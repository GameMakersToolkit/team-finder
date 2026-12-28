import React from "react";
import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { getPortfolioLink } from "../../src/common/components/PortfolioSites";
import { OptionalPortfolioLinks } from "../../src/common/components/OptionalPortfolioLinks";

vi.mock("react-svg", () => ({
  ReactSVG: ({ src }: { src: string }) => <span data-testid="svg-icon" data-src={src} />,
}));

describe("getPortfolioLink", () => {
  it("extracts site icons and labels for known portfolio hosts", () => {
    expect(getPortfolioLink("https://alice.itch.io/my-game")).toEqual({
      icon: "itchio-small",
      url: "https://alice.itch.io/my-game",
      label: "alice",
    });

    expect(getPortfolioLink("http://github.com/devuser/repo?tab=1")).toEqual({
      icon: "github",
      url: "https://github.com/devuser/repo",
      label: "devuser",
    });

    expect(getPortfolioLink("https://artstation.com/artist42")).toEqual({
      icon: "artstation",
      url: "https://artstation.com/artist42",
      label: "artist42",
    });

    expect(getPortfolioLink("https://www.linkedin.com/in/jane-doe")).toEqual({
      icon: "linkedin",
      url: "https://www.linkedin.com/in/jane-doe",
      label: "jane-doe",
    });

    expect(getPortfolioLink("https://store.steampowered.com/app/12345/Cool_Game")).toEqual({
      icon: "steam",
      url: "https://store.steampowered.com/app/12345/Cool_Game",
      label: "Cool Game",
    });

    expect(getPortfolioLink("https://artist.bandcamp.com/album/ost")).toEqual({
      icon: "bandcamp",
      url: "https://artist.bandcamp.com/album/ost",
      label: "artist",
    });
  });

  it("prefixes https when protocol is omitted, parses Bluesky handles, and rejects malformed or unsafe URLs", () => {
    expect(getPortfolioLink("portfolio.example.org/work")).toEqual({
      icon: "other",
      url: "https://portfolio.example.org/work",
      label: "portfolio.example.org",
    });

    expect(getPortfolioLink("https://bsky.app/profile/alice.bsky.social")).toEqual({
      icon: "bluesky",
      url: "https://bsky.app/profile/alice.bsky.social",
      label: "alice.bsky.social",
    });

    expect(getPortfolioLink("")).toBeNull();
    expect(getPortfolioLink("http://[::1")).toBeNull();
    expect(getPortfolioLink("javascript:alert(1)")).toBeNull();
  });
});

describe("OptionalPortfolioLinks", () => {
  it("renders external anchor links and skips invalid portfolio entries without crashing", () => {
    render(
      <MemoryRouter>
        <OptionalPortfolioLinks
          portfolioLinks={[
            "https://github.com/devuser",
            "https://alice.itch.io",
            "javascript:alert(1)",
            "http://[::1",
          ]}
        />
      </MemoryRouter>
    );

    const devLink = screen.getByRole("link", { name: "devuser" });
    expect(devLink).toHaveAttribute("href", "https://github.com/devuser");
    expect(devLink).toHaveAttribute("target", "_blank");
    expect(screen.getByRole("link", { name: "alice" })).toBeInTheDocument();
  });
});
