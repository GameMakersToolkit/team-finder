import React, { useEffect, useState } from "react";
import { useParams } from 'react-router-dom';
import { Header } from "../../pages/components/Header.tsx";
import Footer from "../../pages/components/Footer.tsx";
import { JamSpecificContext } from "./JamSpecificStyling.tsx";
import { Jam } from "../models/jam.ts";
import { safeGetString, safeSetString } from "../utils/storageUtils.ts";

export const getPreviewCacheKey = (jamId: string) => `theme_${jamId}_preview`;

function safeParseJam(raw: string | null): Partial<Jam> {
  if (!raw) return {};
  try {
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === "object" ? (parsed as Partial<Jam>) : {};
  } catch {
    return {};
  }
}

export const getPreviewTheme = (jamId: string): Jam => {
  const baseJam = safeParseJam(safeGetString(`theme_${jamId}`));
  const key = getPreviewCacheKey(jamId);

  if (!safeGetString(key)) {
    safeSetString(key, JSON.stringify(baseJam));
  }

  const previewJam = safeParseJam(safeGetString(key));
  return {
    styles: {},
    ...baseJam,
    ...previewJam,
  } as Jam;
};

export const JamPreviewStyling: React.FC<{slim?: boolean, renderState?: number, children: React.ReactNode}> = ({
  slim = false,
  renderState = 0,
  children,
}) => {
    const { jamId } = useParams();
    const [activeJam, setActiveJam] = useState<Jam>();

    useEffect(() => {
      if (!jamId) return;
      setActiveJam(getPreviewTheme(jamId));
    }, [jamId, renderState]);

    useEffect(() => {
      if (!activeJam?.styles) return;
      Object.entries(activeJam.styles)
        .filter(([styleName]) => styleName.startsWith("--"))
        .forEach(([styleName, value]) => document.documentElement.style.setProperty(styleName, value));
    }, [activeJam]);

    if (activeJam == null) {
        return (<></>)
    }

    return (
        <JamSpecificContext.Provider value={activeJam}>
            {!slim && <Header isPreview={true} />}
            {children}
            {!slim && <Footer />}
        </JamSpecificContext.Provider>
    )
}
