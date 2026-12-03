import { useId } from "react";
import {
  Calculator,
  Calendar,
  Camera,
  Clock,
  Code2,
  Folder,
  Globe,
  Image as ImageIcon,
  Instagram,
  Mail,
  MapPin,
  MessageCircle,
  MessageSquare,
  Music,
  Phone,
  Play,
  Settings,
  ShoppingBag,
  StickyNote,
  Terminal,
  User,
} from "lucide-react";
import type { IconPackId, InstalledAppItem } from "../types/launcher";
import {
  isArtifactIconPack,
  isIllustratedIconPack,
  isLiquidGoldObsidianIconPack,
  isLunaHolographicIconPack,
  resolveIllustratedIconUrl,
} from "../data/iconPackRegistry";
import { HilmArtifactGlyph } from "./HilmArtifactGlyph";

interface AppGlyphProps {
  app: InstalledAppItem;
  iconPack: IconPackId;
  customIconDataUrl?: string;
  sizeClass?: string;
}

type LunaWarmMode = "copper-amber" | "copper-rim" | "amber-glint" | "cool";

const LUNA_WARM_AFFINITY_KEYS = new Set([
  "camera",
  "music",
  "settings",
  "notes",
  "terminal",
  "bank",
]);

function resolveLunaWarmProfile(packageName: string, iconKey: string): {
  mode: LunaWarmMode;
  angleDeg: number;
} {
  let hash = 0;
  for (let i = 0; i < packageName.length; i++) {
    hash = (hash * 31 + packageName.charCodeAt(i)) | 0;
  }
  const absHash = Math.abs(hash);
  const angles = [-42, 36, 138, -144];
  const angleDeg = angles[absHash % angles.length];

  if (LUNA_WARM_AFFINITY_KEYS.has(iconKey)) {
    return {
      mode: absHash % 3 === 0 ? "copper-rim" : "copper-amber",
      angleDeg,
    };
  }

  const bucket = absHash % 5;
  const mode: LunaWarmMode =
    bucket === 0
      ? "copper-amber"
      : bucket <= 2
        ? "copper-rim"
        : bucket === 3
          ? "amber-glint"
          : "cool";

  return { mode, angleDeg };
}

export function AppGlyph({
  app,
  iconPack,
  customIconDataUrl,
  sizeClass = "w-7 h-7",
}: AppGlyphProps) {
  const rawId = useId();
  const safeId = rawId.replace(/[^a-zA-Z0-9_-]/g, "");
  const goldGradId = `hilm-gold-${safeId}`;
  const lunaCopperGradId = `hilm-luna-copper-${safeId}`;

  if (customIconDataUrl) {
    return (
      <img
        src={customIconDataUrl}
        alt={app.label}
        referrerPolicy="no-referrer"
        className={`${sizeClass} rounded-md object-cover`}
      />
    );
  }

  const illustratedUrl = resolveIllustratedIconUrl(iconPack, app);
  if (illustratedUrl) {
    return (
      <img
        src={illustratedUrl}
        alt={app.label}
        referrerPolicy="no-referrer"
        className={`${sizeClass} object-contain drop-shadow-[0_4px_10px_rgba(2,6,18,0.65)]`}
      />
    );
  }

  if (isArtifactIconPack(iconPack)) {
    return <HilmArtifactGlyph app={app} sizeClass={sizeClass} />;
  }

  const isLunaHolo = isLunaHolographicIconPack(iconPack);
  const lunaProfile = isLunaHolo ? resolveLunaWarmProfile(app.packageName, app.iconKey) : null;
  const isLiquidGold = isLiquidGoldObsidianIconPack(iconPack);
  const illustratedFallback = isIllustratedIconPack(iconPack);
  const isObsidianFallback = illustratedFallback && iconPack === "obsidian-core";
  const isTronFallback = illustratedFallback && iconPack === "tron-neon";
  const isCyberpunkFallback = illustratedFallback && iconPack === "cyberpunk-holo";

  const colorStyle = (() => {
    if (isLunaHolo) return { color: "#00E5FF" };
    if (isLiquidGold) return { color: `url(#${goldGradId})` };
    if (isObsidianFallback) return { color: "#FFB020" };
    if (isCyberpunkFallback) return { color: "#F472B6" };
    if (isTronFallback) return { color: "#67E8F9" };
    if (illustratedFallback) return { color: "#E2E8F0" };
    switch (iconPack) {
      case "nosso-universo":
        return { color: "#22D3EE" };
      case "monochrome-hud":
        return { color: "#CBD5E1" };
      case "orbital-glow":
        return { color: "#F59E0B" };
      case "system-default":
      default:
        return { color: app.accentHex };
    }
  })();

  const props = {
    className: isLunaHolo
      ? "relative z-10 w-[70%] h-[70%] drop-shadow-[0_0_8px_rgba(0,229,255,0.78)]"
      : isLiquidGold
        ? "relative z-10 w-[62%] h-[62%]"
        : illustratedFallback
          ? "relative z-10 w-[56%] h-[56%]"
          : sizeClass,
    style: isLiquidGold ? { filter: `url(#${goldGradId}-relief)` } : colorStyle,
    fill: isLiquidGold ? `url(#${goldGradId})` : undefined,
    fillOpacity: isLiquidGold ? 0.92 : undefined,
    stroke: isLiquidGold ? `url(#${goldGradId})` : undefined,
    strokeWidth: isLunaHolo ? 1.75 : isLiquidGold ? 2.6 : 1.9,
  };

  const glyphNode = (() => {
    switch (app.iconKey) {
      case "phone":
        return <Phone {...props} />;
      case "message":
        return <MessageSquare {...props} />;
      case "chat":
        return <MessageCircle {...props} />;
      case "instagram":
        return <Instagram {...props} />;
      case "youtube":
        return <Play {...props} />;
      case "music":
        return <Music {...props} />;
      case "globe":
        return <Globe {...props} />;
      case "camera":
        return <Camera {...props} />;
      case "image":
        return <ImageIcon {...props} />;
      case "map":
        return <MapPin {...props} />;
      case "calendar":
        return <Calendar {...props} />;
      case "notes":
        return <StickyNote {...props} />;
      case "folder":
        return <Folder {...props} />;
      case "code":
        return <Code2 {...props} />;
      case "terminal":
        return <Terminal {...props} />;
      case "calculator":
        return <Calculator {...props} />;
      case "clock":
        return <Clock {...props} />;
      case "mail":
        return <Mail {...props} />;
      case "store":
        return <ShoppingBag {...props} />;
      case "contacts":
        return <User {...props} />;
      case "discord":
        return (
          <svg viewBox="0 0 24 24" className={props.className} style={props.style} aria-hidden="true">
            <path
              fill={isLiquidGold ? `url(#${goldGradId})` : colorStyle.color}
              d="M19.27 5.33C17.94 4.71 16.5 4.26 15 4a.09.09 0 0 0-.07.03c-.18.33-.39.76-.53 1.09a16.09 16.09 0 0 0-4.8 0c-.14-.34-.35-.76-.54-1.09-.01-.02-.04-.03-.07-.03-1.5.26-2.93.71-4.27 1.33-.01 0-.02.01-.03.02-2.72 4.07-3.47 8.03-3.1 11.95 0 .02.01.04.03.05 1.8 1.32 3.53 2.12 5.24 2.65.03.01.06 0 .07-.02.4-.55.76-1.13 1.07-1.74.02-.04 0-.08-.04-.09-.57-.22-1.11-.48-1.64-.78-.04-.02-.04-.08-.01-.11.11-.08.22-.17.33-.25.02-.02.05-.02.07-.01 3.44 1.57 7.15 1.57 10.55 0 .02-.01.05-.01.07.01.11.09.22.17.33.26.04.03.04.09-.01.11-.52.31-1.07.56-1.64.78-.04.01-.05.06-.04.09.32.61.68 1.19 1.07 1.74.03.01.06.02.09.01 1.72-.53 3.45-1.33 5.25-2.65.02-.01.03-.03.03-.05.44-4.53-.73-8.46-3.1-11.95-.01-.01-.02-.02-.04-.02zM8.52 14.91c-1.03 0-1.89-.95-1.89-2.12s.84-2.12 1.89-2.12c1.06 0 1.9.96 1.89 2.12 0 1.17-.84 2.12-1.89 2.12zm6.97 0c-1.03 0-1.89-.95-1.89-2.12s.84-2.12 1.89-2.12c1.06 0 1.9.96 1.89 2.12 0 1.17-.83 2.12-1.89 2.12z"
            />
          </svg>
        );
      case "bank":
        return (
          <svg viewBox="0 0 24 24" className={props.className} style={props.style} aria-hidden="true">
            <path
              fill={isLiquidGold ? `url(#${goldGradId})` : colorStyle.color}
              d="M4 5.5C4 4.67 4.67 4 5.5 4h2.2c.83 0 1.5.67 1.5 1.5v7.1l5.6-7.7A2 2 0 0 1 16.42 4H18.5C19.33 4 20 4.67 20 5.5v13c0 .83-.67 1.5-1.5 1.5h-2.2c-.83 0-1.5-.67-1.5-1.5v-7.1l-5.6 7.7A2 2 0 0 1 7.58 20H5.5C4.67 20 4 19.33 4 18.5v-13z"
            />
          </svg>
        );
      case "settings":
      default:
        return <Settings {...props} />;
    }
  })();

  if (isLunaHolo && lunaProfile) {
    const hasCopperArc =
      lunaProfile.mode === "copper-amber" || lunaProfile.mode === "copper-rim";
    const hasAmberGlint =
      lunaProfile.mode === "copper-amber" || lunaProfile.mode === "amber-glint";

    return (
      <span className={`${sizeClass} relative flex items-center justify-center shrink-0 select-none`}>
        <span
          aria-hidden="true"
          className="pointer-events-none absolute inset-[-12%] rounded-full bg-[radial-gradient(circle,rgba(10,20,36,0.68)_0%,rgba(5,7,11,0.30)_52%,transparent_76%)]"
        />
        <svg viewBox="0 0 40 40" className="pointer-events-none absolute inset-0 w-full h-full opacity-90" aria-hidden="true">
          <defs>
            <linearGradient id={lunaCopperGradId} x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#C47A48" stopOpacity="0.15" />
              <stop offset="32%" stopColor="#C47A48" stopOpacity="0.92" />
              <stop offset="55%" stopColor="#FFB45C" stopOpacity="0.98" />
              <stop offset="82%" stopColor="#C47A48" stopOpacity="0.85" />
              <stop offset="100%" stopColor="#C47A48" stopOpacity="0.15" />
            </linearGradient>
          </defs>
          <circle cx="20" cy="20" r="17.5" fill="none" stroke="#398BFF" strokeOpacity="0.44" strokeWidth="0.95" strokeDasharray="16 10 5 10" />
          <path d="M 8 11 A 15 15 0 0 1 16 6.5" fill="none" stroke="#D9F7FF" strokeOpacity="0.72" strokeWidth="1.05" strokeLinecap="round" />
          <g transform={`rotate(${lunaProfile.angleDeg} 20 20)`}>
            {hasCopperArc && (
              <path
                d="M 35.6 12.2 A 17.5 17.5 0 0 1 35.6 27.8"
                fill="none"
                stroke={`url(#${lunaCopperGradId})`}
                strokeWidth="1.35"
                strokeLinecap="round"
              />
            )}
            {hasAmberGlint ? (
              <circle cx="37.2" cy="20" r="1.2" fill="#FFB45C" />
            ) : (
              <circle cx="37.5" cy="20" r="0.95" fill="#D9F7FF" fillOpacity="0.88" />
            )}
          </g>
        </svg>
        {glyphNode}
      </span>
    );
  }

  return glyphNode;
}
