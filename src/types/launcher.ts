export type LauncherThemeId = "default" | "luna" | "maya" | "iris";

export type IconPackId =
  | "hilm-artifacts"
  | "obsidian-core"
  | "cyberpunk-holo"
  | "tron-neon"
  | "liquid-gold-obsidian"
  | "titanium-liquid"
  | "nosso-universo"
  | "monochrome-hud"
  | "orbital-glow"
  | "system-default";

export type SlotPosition =
  | "DOCK_1"
  | "DOCK_2"
  | "DOCK_4"
  | "DOCK_5"
  | "TOP_1"
  | "TOP_2"
  | "TOP_3"
  | "TOP_4"
  | "TOP_5"
  | "LEFT_1"
  | "LEFT_2"
  | "LEFT_3"
  | "LEFT_4"
  | "LEFT_5"
  | "RIGHT_1"
  | "RIGHT_2"
  | "RIGHT_3"
  | "RIGHT_4"
  | "RIGHT_5";

export type AppCategory =
  | "all"
  | "communication"
  | "media"
  | "finance"
  | "utilities"
  | "system";

export type TransitionEffectId =
  | "portal"
  | "disintegration"
  | "light_scan"
  | "dimensional_slide"
  | "energy_dissolve"
  | "classic";

export type KeyboardStyleId =
  | "auto"
  | "hilm_classic"
  | "luna_holo"
  | "maya_ceramic"
  | "iris_lumen"
  | "obsidian_stealth"
  | "tron_vector"
  | "titanium_liquid"
  | "crt_retro"
  | "hex_honeycomb"
  | "pixel_8bit";

export type KeyboardKeyShape =
  | "auto"
  | "rounded"
  | "chamfer"
  | "pill"
  | "square"
  | "underline"
  | "hex"
  | "pixel";

export interface InstalledAppItem {
  packageName: string;
  label: string;
  category: Exclude<AppCategory, "all">;
  iconKey: string;
  accentHex: string;
  notifications: number;
  aliases: string[];
  dynamicShortcuts: string[];
}

export interface SlotItem {
  position: SlotPosition;
  type: "app" | "folder" | "empty";
  packageName?: string;
  customLabel?: string;
  folderTitle?: string;
  folderPackages?: string[];
}

export interface HudThemePreset {
  id: LauncherThemeId;
  name: string;
  subtitle: string;
  wallpaperUrl: string;
  primaryHex: string;
  secondaryHex: string;
  coreMode: "center" | "orbital-corner" | "palm-anchor";
}

export interface LauncherConfigState {
  schema: "nosso_universo_layout_v2";
  themeId: LauncherThemeId;
  iconPack: IconPackId;
  hudOpacity: number;
  hudGlow: number;
  customColorsEnabled: boolean;
  primaryHex: string;
  secondaryHex: string;
  transitionEffect: TransitionEffectId;
  transitionDurationMs: number;
  keyboardStyle: KeyboardStyleId;
  keyboardShape: KeyboardKeyShape;
  showClockWidget: boolean;
  showBatteryWidget: boolean;
  showMediaWidget: boolean;
  slots: Record<SlotPosition, SlotItem>;
  hiddenPackages: string[];
  customAliases: Record<string, string[]>;
}

export interface CommandHudResult {
  id: string;
  kind: "math" | "command" | "quick_action" | "app";
  title: string;
  subtitle: string;
  badge: string;
  copyValue?: string;
  app?: InstalledAppItem;
}

export interface AndroidProjectFile {
  path: string;
  size: number;
  isBinary: boolean;
}

export interface AndroidProjectTreeResponse {
  projectName: string;
  gradleVersion: string;
  agpVersion: string;
  compileSdk: number;
  minSdk: number;
  jdkVersion: number;
  files: AndroidProjectFile[];
}

export interface AndroidProjectFileContent {
  path: string;
  isBinary: boolean;
  content: string | null;
  size: number;
}

export interface OtaUpdateResponse {
  status: "up_to_date" | "no_apk_asset" | "update_available" | "error";
  currentVersion?: string;
  latestVersion?: string;
  releaseName?: string;
  releaseNotes?: string;
  publishedAt?: string;
  assetId?: number;
  assetName?: string;
  assetSize?: number;
  downloadUrl?: string;
  error?: string;
  errorCode?: string;
}
