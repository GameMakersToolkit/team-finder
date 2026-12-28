export interface PortfolioLinkData {
  icon: string;
  url: string;
  label: string;
}

export const portfolioSites = [
  {
    host: "itch.io",
    icon: "itchio-small",
    label: (url: URL) => url.host.replace(".itch.io", "")
  },
  {
    host: "artstation.com",
    icon: "artstation",
    label: (url: URL) => url.pathname.split("/")[1] || url.host.replace(".artstation.com", "")
  },
  {
    host: "deviantart.com",
    icon: "deviantart",
    label: (url: URL) => url.pathname.split("/")[1] || url.host.replace(".deviantart.com", "")
  },
  {
    host: "soundcloud.com",
    icon: "soundcloud",
    label: (url: URL) => url.pathname.split("/")[1] || url.host.replace(".soundcloud.com", "")
  },
  {
    host: "github.com",
    icon: "github",
    label: (url: URL) => url.pathname.split("/")[1] || url.host.replace(".github.com", "")
  },
  {
    host: "linkedin.com",
    icon: "linkedin",
    label: (url: URL) => url.pathname.split("/")[2] || url.host.replace(".linkedin.com", "")
  },
  {
    host: "store.steampowered.com",
    icon: "steam",
    label: (url: URL) => url.pathname.split("/")[3]?.replaceAll("_", " ") || url.host
  },
  {
    host: "bandcamp.com",
    icon: "bandcamp",
    label: (url: URL) => url.host.replace(".bandcamp.com", ""),
  },
  {
    host: "youtube.com",
    icon: "youtube",
    label: (url: URL) => url.pathname.split("/")[1] || url.host
  },
  {
    host: "bsky.app",
    icon: "bluesky",
    label: (url: URL) => url.pathname.split("/")[2] || url.pathname.replace("/profile/", "")
  },
  {
    host: "",
    icon: "other",
    label: (_: URL) => ""
  }
];

export const getPortfolioLink = (link: string): PortfolioLinkData | null => {
  const trimmed = link.trim();
  if (!trimmed) {
    return null;
  }

  let url: URL;
  try {
    url = new URL(trimmed);
  } catch {
    if (trimmed.includes("://")) {
      return null;
    }
    try {
      url = new URL(`https://${trimmed}`);
    } catch {
      return null;
    }
  }

  if (url.protocol !== "http:" && url.protocol !== "https:") {
    return null;
  }

  url.protocol = "https:";
  url.search = "";

  for (const site of portfolioSites) {
    if (site.host && url.host.endsWith(site.host)) {
      return {
        icon: site.icon,
        url: url.toString(),
        label: site.label(url) || url.host,
      };
    }
  }

  return {
    icon: "other",
    url: url.toString(),
    label: url.host,
  };
};
