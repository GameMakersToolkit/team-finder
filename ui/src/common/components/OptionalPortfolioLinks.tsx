import React from "react";
import { PortfolioIcon } from "./PortfolioIcon.tsx";
import { getPortfolioLink, PortfolioLinkData } from "./PortfolioSites.ts";

const PortfolioLink: React.FC<PortfolioLinkData> = ({ icon, url, label }) => {
  return (
    <a href={url} target="_blank" rel="noreferrer" className="text-xs flex">
      <span className="mr-1">
        <PortfolioIcon site={icon} override_classes={undefined} />
      </span>
      {label}
    </a>
  );
};

export const OptionalPortfolioLinks: React.FC<{ portfolioLinks: string[] }> = ({ portfolioLinks }) => {
  const parsedLinks = portfolioLinks
    .map(getPortfolioLink)
    .filter((data): data is PortfolioLinkData => Boolean(data && data.label));

  return (
    <div className="mt-2 flex flex-row flex-wrap justify-unset gap-y-1 gap-x-2 fill-[var(--theme-accent-dark)]">
      {parsedLinks.map((data) => (
        <PortfolioLink
          key={`portfolio-link--${data.url}`}
          icon={data.icon}
          url={data.url}
          label={data.label}
        />
      ))}
    </div>
  );
};
