import type { IconPackId, InstalledAppItem } from "../types/launcher";

export interface IconPackDefinition {
  id: IconPackId;
  name: string;
  subtitle: string;
  kind: "illustrated" | "procedural";
}

export const ICON_PACK_CATALOG: IconPackDefinition[] = [
  {
    id: "hilm-artifacts",
    name: "HILM Artefatos 3D",
    subtitle: "Esculturas 3D em vidro óptico e metal escuro com arquétipos universais",
    kind: "illustrated",
  },
  {
    id: "obsidian-core",
    name: "Obsidian Core",
    subtitle: "Monolito escuro com linhas de energia âmbar incandescentes",
    kind: "illustrated",
  },
  {
    id: "cyberpunk-holo",
    name: "Cyberpunk Holo",
    subtitle: "Moldura néon ciano e magenta com brilho holográfico",
    kind: "illustrated",
  },
  {
    id: "tron-neon",
    name: "Tron Neon",
    subtitle: "Circuito vetorial ciano de alto contraste",
    kind: "illustrated",
  },
  {
    id: "liquid-gold-obsidian",
    name: "Liquid Gold & Obsidian",
    subtitle: "Ouro líquido esculpido sobre vidro fumê obsidiana",
    kind: "illustrated",
  },
  {
    id: "titanium-liquid",
    name: "Titanium Liquid",
    subtitle: "Acabamento metálico escovado com reflexos especulares",
    kind: "illustrated",
  },
  {
    id: "nosso-universo",
    name: "Nosso Universo HUD",
    subtitle: "Glifos vetoriais limpos em ciano orbital",
    kind: "procedural",
  },
  {
    id: "monochrome-hud",
    name: "Monocromático Prata",
    subtitle: "Traços minimalistas em prata técnica",
    kind: "procedural",
  },
  {
    id: "orbital-glow",
    name: "Orbital Âmbar",
    subtitle: "Glifos com destaque em âmbar solar",
    kind: "procedural",
  },
  {
    id: "system-default",
    name: "Originais do Sistema",
    subtitle: "Cores características individuais de cada aplicativo",
    kind: "procedural",
  },
];

const PACKAGE_TO_ICON_FILE: Record<string, string> = {
  "com.whatsapp": "whatsapp.png",
  "com.nu.production": "nubank.png",
  "com.spotify.music": "spotify.png",
  "com.android.chrome": "browser.png",
  "com.instagram.android": "instagram.png",
  "com.google.android.youtube": "youtube.png",
  "com.discord": "discord.png",
  "com.android.dialer": "phone.png",
  "com.google.android.apps.messaging": "messages.png",
  "com.android.camera2": "camera.png",
  "com.google.android.apps.photos": "gallery.png",
  "com.android.settings": "settings.png",
  "com.itsaky.androidide": "androidide.png",
  "com.github.android": "github.png",
  "com.nossouniverso.notes": "notes.png",
  "com.google.android.apps.maps": "maps.png",
  "com.google.android.gm": "gmail.png",
  "com.google.android.calendar": "calendar.png",
  "com.google.android.apps.nbu.files": "files.png",
  "com.google.android.calculator": "calculator.png",
  "com.google.android.deskclock": "clock.png",
  "com.android.vending": "playstore.png",
  "com.google.android.apps.youtube.music": "music.png",
};

const ICON_KEY_TO_FILE: Record<string, string> = {
  chat: "whatsapp.png",
  bank: "nubank.png",
  music: "spotify.png",
  globe: "browser.png",
  instagram: "instagram.png",
  youtube: "youtube.png",
  discord: "discord.png",
  phone: "phone.png",
  message: "messages.png",
  camera: "camera.png",
  image: "gallery.png",
  settings: "settings.png",
  terminal: "androidide.png",
  code: "github.png",
  notes: "notes.png",
  map: "maps.png",
  mail: "gmail.png",
  calendar: "calendar.png",
  folder: "files.png",
  calculator: "calculator.png",
  clock: "clock.png",
  store: "playstore.png",
};

const PACK_AVAILABLE_FILES: Partial<Record<IconPackId, Set<string>>> = {
  "hilm-artifacts": new Set([
    "androidide.png",
    "browser.png",
    "calculator.png",
    "calendar.png",
    "camera.png",
    "clock.png",
    "contacts.png",
    "discord.png",
    "files.png",
    "gallery.png",
    "github.png",
    "gmail.png",
    "instagram.png",
    "maps.png",
    "messages.png",
    "music.png",
    "notes.png",
    "nubank.png",
    "phone.png",
    "playstore.png",
    "settings.png",
    "spotify.png",
    "whatsapp.png",
    "youtube.png",
  ]),
  "obsidian-core": new Set([
    "androidide.png",
    "browser.png",
    "calculator.png",
    "calendar.png",
    "camera.png",
    "clock.png",
    "contacts.png",
    "discord.png",
    "files.png",
    "gallery.png",
    "github.png",
    "gmail.png",
    "instagram.png",
    "maps.png",
    "messages.png",
    "music.png",
    "notes.png",
    "nubank.png",
    "phone.png",
    "playstore.png",
    "settings.png",
    "spotify.png",
    "whatsapp.png",
    "youtube.png",
  ]),
  "cyberpunk-holo": new Set([
    "androidide.png",
    "browser.png",
    "calculator.png",
    "calendar.png",
    "camera.png",
    "clock.png",
    "contacts.png",
    "discord.png",
    "files.png",
    "gallery.png",
    "github.png",
    "gmail.png",
    "instagram.png",
    "maps.png",
    "messages.png",
    "music.png",
    "notes.png",
    "nubank.png",
    "phone.png",
    "playstore.png",
    "settings.png",
    "spotify.png",
    "whatsapp.png",
    "youtube.png",
  ]),
  "tron-neon": new Set([
    "androidide.png",
    "browser.png",
    "calculator.png",
    "calendar.png",
    "camera.png",
    "clock.png",
    "contacts.png",
    "discord.png",
    "files.png",
    "gallery.png",
    "github.png",
    "gmail.png",
    "instagram.png",
    "maps.png",
    "messages.png",
    "music.png",
    "notes.png",
    "nubank.png",
    "phone.png",
    "playstore.png",
    "settings.png",
    "spotify.png",
    "whatsapp.png",
    "youtube.png",
  ]),
  "liquid-gold-obsidian": new Set([
    "androidide.png",
    "browser.png",
    "calculator.png",
    "calendar.png",
    "camera.png",
    "contacts.png",
    "files.png",
    "gallery.png",
    "github.png",
    "gmail.png",
    "instagram.png",
    "maps.png",
    "messages.png",
    "notes.png",
    "phone.png",
    "playstore.png",
    "settings.png",
    "spotify.png",
    "whatsapp.png",
    "youtube.png",
  ]),
  "titanium-liquid": new Set([
    "androidide.png",
    "browser.png",
    "calculator.png",
    "calendar.png",
    "camera.png",
    "contacts.png",
    "files.png",
    "gallery.png",
    "github.png",
    "gmail.png",
    "instagram.png",
    "maps.png",
    "messages.png",
    "notes.png",
    "phone.png",
    "playstore.png",
    "settings.png",
    "spotify.png",
    "whatsapp.png",
    "youtube.png",
  ]),
};

export function isArtifactIconPack(iconPack: IconPackId): boolean {
  return iconPack === "hilm-artifacts";
}

export function isIllustratedIconPack(iconPack: IconPackId): boolean {
  return (
    iconPack === "hilm-artifacts" ||
    iconPack === "obsidian-core" ||
    iconPack === "cyberpunk-holo" ||
    iconPack === "tron-neon" ||
    iconPack === "liquid-gold-obsidian" ||
    iconPack === "titanium-liquid"
  );
}

export function isLiquidGoldObsidianIconPack(iconPack: IconPackId): boolean {
  return iconPack === "liquid-gold-obsidian";
}

export function isLunaHolographicIconPack(iconPack: IconPackId): boolean {
  return iconPack === "nosso-universo";
}

export function resolveIllustratedIconUrl(
  iconPack: IconPackId,
  app: InstalledAppItem,
): string | null {
  const available = PACK_AVAILABLE_FILES[iconPack];
  if (!available) return null;
  const candidate =
    PACKAGE_TO_ICON_FILE[app.packageName] ?? ICON_KEY_TO_FILE[app.iconKey];
  if (!candidate || !available.has(candidate)) {
    return null;
  }
  return `/assets/icon-packs/${iconPack}/${candidate}`;
}
