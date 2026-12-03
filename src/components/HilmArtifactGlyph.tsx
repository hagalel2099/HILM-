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
import type { InstalledAppItem } from "../types/launcher";

interface HilmArtifactGlyphProps {
  app: InstalledAppItem;
  sizeClass?: string;
}

const ARCHETYPE_BASES: Record<string, string> = {
  camera: "/assets/icon-packs/hilm-artifacts/bases/base_optical_lens.png",
  image: "/assets/icon-packs/hilm-artifacts/bases/base_optical_lens.png",
  music: "/assets/icon-packs/hilm-artifacts/bases/base_acoustic_waves.png",
  youtube: "/assets/icon-packs/hilm-artifacts/bases/base_acoustic_waves.png",
  chat: "/assets/icon-packs/hilm-artifacts/bases/base_communication_pulses.png",
  message: "/assets/icon-packs/hilm-artifacts/bases/base_communication_pulses.png",
  phone: "/assets/icon-packs/hilm-artifacts/bases/base_communication_pulses.png",
  discord: "/assets/icon-packs/hilm-artifacts/bases/base_communication_pulses.png",
  mail: "/assets/icon-packs/hilm-artifacts/bases/base_communication_pulses.png",
  globe: "/assets/icon-packs/hilm-artifacts/bases/base_orbital_glass_orb.png",
  map: "/assets/icon-packs/hilm-artifacts/bases/base_orbital_glass_orb.png",
  settings: "/assets/icon-packs/hilm-artifacts/bases/base_precision_mechanics.png",
  clock: "/assets/icon-packs/hilm-artifacts/bases/base_precision_mechanics.png",
  calculator: "/assets/icon-packs/hilm-artifacts/bases/base_precision_mechanics.png",
  terminal: "/assets/icon-packs/hilm-artifacts/bases/base_precision_mechanics.png",
};

export function HilmArtifactGlyph({ app, sizeClass = "w-7 h-7" }: HilmArtifactGlyphProps) {
  const baseUrl =
    ARCHETYPE_BASES[app.iconKey] ??
    "/assets/icon-packs/hilm-artifacts/bases/base_glass_planes.png";

  const iconProps = {
    className: "relative z-10 w-[52%] h-[52%] drop-shadow-[0_2px_6px_rgba(0,0,0,0.85)]",
    style: { color: app.accentHex },
    strokeWidth: 2,
  };

  const renderOverlay = () => {
    switch (app.iconKey) {
      case "phone":
        return <Phone {...iconProps} />;
      case "message":
        return <MessageSquare {...iconProps} />;
      case "chat":
        return <MessageCircle {...iconProps} />;
      case "instagram":
        return <Instagram {...iconProps} />;
      case "youtube":
        return <Play {...iconProps} />;
      case "music":
        return <Music {...iconProps} />;
      case "globe":
        return <Globe {...iconProps} />;
      case "camera":
        return <Camera {...iconProps} />;
      case "image":
        return <ImageIcon {...iconProps} />;
      case "map":
        return <MapPin {...iconProps} />;
      case "calendar":
        return <Calendar {...iconProps} />;
      case "notes":
        return <StickyNote {...iconProps} />;
      case "folder":
        return <Folder {...iconProps} />;
      case "code":
        return <Code2 {...iconProps} />;
      case "terminal":
        return <Terminal {...iconProps} />;
      case "calculator":
        return <Calculator {...iconProps} />;
      case "clock":
        return <Clock {...iconProps} />;
      case "mail":
        return <Mail {...iconProps} />;
      case "store":
        return <ShoppingBag {...iconProps} />;
      case "contacts":
        return <User {...iconProps} />;
      case "settings":
      default:
        return <Settings {...iconProps} />;
    }
  };

  return (
    <span className={`${sizeClass} relative inline-flex items-center justify-center shrink-0 rounded-xl overflow-hidden`}>
      <img
        src={baseUrl}
        alt=""
        aria-hidden="true"
        className="absolute inset-0 w-full h-full object-cover"
      />
      {renderOverlay()}
    </span>
  );
}
