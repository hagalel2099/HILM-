export type SlotId =
  | "dock_1"
  | "dock_2"
  | "dock_4"
  | "dock_5"
  | "top_1"
  | "top_2"
  | "top_3"
  | "top_4"
  | "top_5"
  | "left_1"
  | "left_2"
  | "left_3"
  | "left_4"
  | "left_5"
  | "right_1"
  | "right_2"
  | "right_3"
  | "right_4"
  | "right_5";

export type BuiltInIconPackId =
  | "hilm-artifacts"
  | "luna-holographic"
  | "maya-ceramic-gold"
  | "obsidian-core"
  | "cyberpunk-holo"
  | "tron-neon"
  | "titanium-liquid"
  | "liquid-gold-obsidian"
  | "nosso-universo"
  | "monochrome-hud"
  | "orbital-glow"
  | "system-default";

export type IconPackId = BuiltInIconPackId | (string & {});

export interface IconPackIconEntry {
  key: string;
  label: string;
  file: string;
  iconKeys?: string[];
  packages?: string[];
  keywords?: string[];
}

export interface IconPackDescriptor {
  id: IconPackId;
  name: string;
  description: string;
  author: string;
  version: string;
  kind: "illustrated" | "hud-style" | "system-default";
  basePath?: string;
  previewIcons?: string[];
  icons?: IconPackIconEntry[];
}

export type LauncherThemeId =
  | "default"
  | "luna-entre-luz-e-sombra"
  | "maya-holographic-presence";

export type KeyboardStyleId =
  | "auto"
  | "default"
  | "luna-entre-luz-e-sombra"
  | "maya-holographic-presence"
  | "iris-solar"
  | "obsidiana-stealth"
  | "hud-tron"
  | "titanio-liquido"
  | "terminal-retro"
  | "colmeia-hexagonal"
  | "pixel-8bits";

export type KeyboardKeyShapeId =
  | "auto"
  | "rounded"
  | "chamfered"
  | "pill"
  | "square"
  | "underline"
  | "hexagon"
  | "pixel";

export type WallpaperId =
  | "ref-horizon"
  | "luna-shadow-light"
  | "maya-holographic-presence"
  | "hilm-void"
  | "obsidian-grid"
  | "solar-nebula"
  | "custom";

export type TransitionEffectId =
  | "portal"
  | "digital-disintegration"
  | "light-sweep"
  | "dimensional-slide"
  | "energy-dissolve"
  | "classic";

export interface TransitionConfig {
  enabled: boolean;
  effect: TransitionEffectId;
  durationMs: number;
}

export interface InstalledAppItem {
  packageName: string;
  activityName: string;
  label: string;
  category: string;
  accentHex: string;
  iconKey: string;
}

export interface HilmKeyboardSnippet {
  id: string;
  trigger: string;
  text: string;
}

export type LauncherGestureTrigger =
  | "swipeUp"
  | "swipeDown"
  | "doubleTap"
  | "coreLongPress";

export type LauncherGestureAction =
  | "command_hud"
  | "app_drawer"
  | "notifications"
  | "edit_mode"
  | "settings"
  | "top_drawer"
  | "camera"
  | "none";

export interface LauncherGesturesConfig {
  swipeUp: LauncherGestureAction;
  swipeDown: LauncherGestureAction;
  doubleTap: LauncherGestureAction;
  coreLongPress: LauncherGestureAction;
}

export interface HudAccentConfig {
  enabled: boolean;
  primaryHex: string;
  secondaryHex: string;
  glowIntensity: number;
}

export interface ShortcutSlotConfig {
  slotId: SlotId;
  packageName: string | null;
  customLabel?: string;
  customIconDataUrl?: string;
}

export interface LauncherPersistedState {
  slots: Record<SlotId, ShortcutSlotConfig>;
  themeId?: LauncherThemeId;
  keyboardStyle?: KeyboardStyleId;
  keyboardKeyShape?: KeyboardKeyShapeId;
  keyboardAutocorrect?: boolean;
  keyboardPressEffect?: boolean;
  keyboardSnippets?: HilmKeyboardSnippet[];
  keyboardNightAdaptive?: boolean;
  keyboardNightStyle?: Exclude<KeyboardStyleId, "auto">;
  keyboardAppRules?: Record<string, Exclude<KeyboardStyleId, "auto">>;
  gestures?: LauncherGesturesConfig;
  hudAccent?: HudAccentConfig;
  iconPack: IconPackId;
  wallpaperId: WallpaperId;
  customWallpaperUrl?: string;
  panelOpacity: number;
  recentPackages: string[];
  transition: TransitionConfig;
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

export interface LauncherUpdateCheckResponse {
  status: "up_to_date" | "update_available" | "no_apk_asset";
  installedVersion: string;
  latestVersion: string;
  releaseName: string;
  publishedAt: string | null;
  releaseNotes: string | null;
  assetId: number | null;
  assetName: string | null;
  assetSizeBytes: number | null;
  downloadPath: string | null;
}
