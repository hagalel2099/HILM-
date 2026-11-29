import { useEffect, useState } from "react";
import { Download } from "lucide-react";
import {
  DEFAULT_GESTURES_CONFIG,
  DEFAULT_HUD_ACCENT_CONFIG,
  DEFAULT_KEYBOARD_SNIPPETS,
  DEFAULT_LAUNCHER_STATE,
  SLOT_IDS,
  TRANSITION_EFFECTS,
} from "./data/launcherCatalog";
import type {
  HilmKeyboardSnippet,
  HudAccentConfig,
  IconPackId,
  InstalledAppItem,
  KeyboardKeyShapeId,
  KeyboardStyleId,
  LauncherGestureAction,
  LauncherGesturesConfig,
  LauncherPersistedState,
  LauncherThemeId,
  ShortcutSlotConfig,
  SlotId,
  TransitionConfig,
  TransitionEffectId,
  WallpaperId,
} from "./types/launcher";
import { LauncherPhonePreview } from "./components/LauncherPhonePreview";
import {
  StudioWorkspacePanel,
  type WorkspaceTab,
} from "./components/StudioWorkspacePanel";

const STORAGE_KEY = "nosso_universo_launcher_state_v1";
const VALID_TRANSITION_EFFECTS = new Set<TransitionEffectId>(
  TRANSITION_EFFECTS.map((item) => item.id)
);
const VALID_KEYBOARD_STYLES = new Set<KeyboardStyleId>([
  "auto",
  "default",
  "luna-entre-luz-e-sombra",
  "maya-holographic-presence",
  "iris-solar",
  "obsidiana-stealth",
  "hud-tron",
  "titanio-liquido",
  "terminal-retro",
  "colmeia-hexagonal",
  "pixel-8bits",
]);
const VALID_KEYBOARD_KEY_SHAPES = new Set<KeyboardKeyShapeId>([
  "auto",
  "rounded",
  "chamfered",
  "pill",
  "square",
  "underline",
  "hexagon",
  "pixel",
]);

const VALID_GESTURE_ACTIONS = new Set<LauncherGestureAction>([
  "command_hud",
  "app_drawer",
  "notifications",
  "edit_mode",
  "settings",
  "top_drawer",
  "camera",
  "none",
]);

function isNonAutoKeyboardStyle(
  value: unknown
): value is Exclude<KeyboardStyleId, "auto"> {
  return (
    typeof value === "string" &&
    value !== "auto" &&
    VALID_KEYBOARD_STYLES.has(value as KeyboardStyleId)
  );
}

function normalizeKeyboardSnippets(
  raw: unknown,
  fallback: HilmKeyboardSnippet[] = DEFAULT_KEYBOARD_SNIPPETS
): HilmKeyboardSnippet[] {
  if (!Array.isArray(raw)) return fallback;
  const result: HilmKeyboardSnippet[] = [];
  const seenTriggers = new Set<string>();
  for (let i = 0; i < raw.length; i++) {
    const item = raw[i];
    if (!item || typeof item !== "object") continue;
    const obj = item as Partial<HilmKeyboardSnippet>;
    const cleanTrigger = String(obj.trigger ?? "")
      .trim()
      .replace(/^\/+/, "")
      .toLowerCase()
      .replace(/[^a-z0-9_-]/g, "");
    const cleanText = String(obj.text ?? "").trim();
    if (!cleanTrigger || !cleanText || seenTriggers.has(cleanTrigger)) continue;
    seenTriggers.add(cleanTrigger);
    result.push({
      id: typeof obj.id === "string" && obj.id.trim() ? obj.id : `snip_${cleanTrigger}_${i}`,
      trigger: cleanTrigger,
      text: cleanText,
    });
  }
  return result;
}

function normalizeKeyboardAppRules(
  raw: unknown,
  fallback: Record<string, Exclude<KeyboardStyleId, "auto">> = {}
): Record<string, Exclude<KeyboardStyleId, "auto">> {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return fallback;
  const result: Record<string, Exclude<KeyboardStyleId, "auto">> = {};
  for (const [pkg, style] of Object.entries(raw as Record<string, unknown>)) {
    const cleanPkg = pkg.trim();
    if (cleanPkg && isNonAutoKeyboardStyle(style)) {
      result[cleanPkg] = style;
    }
  }
  return result;
}

function normalizeGesturesConfig(
  raw?: Partial<LauncherGesturesConfig> | null,
  fallback: LauncherGesturesConfig = DEFAULT_GESTURES_CONFIG
): LauncherGesturesConfig {
  if (!raw || typeof raw !== "object") return fallback;
  const pick = (val: unknown, fb: LauncherGestureAction): LauncherGestureAction =>
    typeof val === "string" && VALID_GESTURE_ACTIONS.has(val as LauncherGestureAction)
      ? (val as LauncherGestureAction)
      : fb;
  return {
    swipeUp: pick(raw.swipeUp, fallback.swipeUp),
    swipeDown: pick(raw.swipeDown, fallback.swipeDown),
    doubleTap: pick(raw.doubleTap, fallback.doubleTap),
    coreLongPress: pick(raw.coreLongPress, fallback.coreLongPress),
  };
}

function normalizeHexColor(val: unknown, fallback: string): string {
  if (typeof val !== "string") return fallback;
  const trimmed = val.trim();
  return /^#[0-9a-fA-F]{6}$/.test(trimmed) ? trimmed.toUpperCase() : fallback;
}

function normalizeHudAccentConfig(
  raw?: Partial<HudAccentConfig> | null,
  fallback: HudAccentConfig = DEFAULT_HUD_ACCENT_CONFIG
): HudAccentConfig {
  if (!raw || typeof raw !== "object") return fallback;
  const glow =
    typeof raw.glowIntensity === "number" && Number.isFinite(raw.glowIntensity)
      ? Math.max(0, Math.min(100, Math.round(raw.glowIntensity)))
      : fallback.glowIntensity;
  return {
    enabled: typeof raw.enabled === "boolean" ? raw.enabled : fallback.enabled,
    primaryHex: normalizeHexColor(raw.primaryHex, fallback.primaryHex),
    secondaryHex: normalizeHexColor(raw.secondaryHex, fallback.secondaryHex),
    glowIntensity: glow,
  };
}

function normalizeTransitionConfig(
  raw?: Partial<TransitionConfig> | null,
  fallback: TransitionConfig = DEFAULT_LAUNCHER_STATE.transition
): TransitionConfig {
  if (!raw || typeof raw !== "object") return fallback;
  const effect =
    raw.effect && VALID_TRANSITION_EFFECTS.has(raw.effect)
      ? raw.effect
      : fallback.effect;
  const durationMs =
    typeof raw.durationMs === "number" && Number.isFinite(raw.durationMs)
      ? Math.max(180, Math.min(600, Math.round(raw.durationMs)))
      : fallback.durationMs;
  const enabled = typeof raw.enabled === "boolean" ? raw.enabled : fallback.enabled;
  return { enabled, effect, durationMs };
}

function normalizeSlots(
  rawSlots?: Record<string, Partial<ShortcutSlotConfig> | undefined> | null,
  fallbackSlots: Record<SlotId, ShortcutSlotConfig> = DEFAULT_LAUNCHER_STATE.slots
): Record<SlotId, ShortcutSlotConfig> {
  const result = { ...fallbackSlots } as Record<SlotId, ShortcutSlotConfig>;
  if (!rawSlots || typeof rawSlots !== "object") return result;

  const hasAnyTopSlot = (["top_1", "top_2", "top_3", "top_4", "top_5"] as SlotId[]).some(
    (id) => rawSlots[id] !== undefined
  );
  if (!hasAnyTopSlot) {
    const legacyPlateMap: Array<[string, SlotId]> = [
      ["plate_top_left", "top_1"],
      ["plate_top_right", "top_2"],
      ["plate_bottom_left", "top_3"],
      ["plate_bottom_right", "top_4"],
    ];
    for (const [legacyKey, targetKey] of legacyPlateMap) {
      const legacy = rawSlots[legacyKey];
      if (legacy && typeof legacy === "object") {
        result[targetKey] = {
          slotId: targetKey,
          packageName: legacy.packageName ?? null,
          customLabel: legacy.customLabel,
          customIconDataUrl: legacy.customIconDataUrl,
        };
      }
    }
  }

  for (const id of SLOT_IDS) {
    const entry = rawSlots[id];
    if (entry && typeof entry === "object") {
      result[id] = {
        slotId: id,
        packageName: entry.packageName ?? null,
        customLabel: entry.customLabel,
        customIconDataUrl: entry.customIconDataUrl,
      };
    }
  }

  return result;
}

function loadInitialState(): LauncherPersistedState {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_LAUNCHER_STATE;
    const parsed = JSON.parse(raw) as Partial<LauncherPersistedState>;
    return {
      slots: normalizeSlots(parsed.slots as Record<string, Partial<ShortcutSlotConfig> | undefined>),
      themeId:
        parsed.themeId === "luna-entre-luz-e-sombra"
          ? "luna-entre-luz-e-sombra"
          : parsed.themeId === "maya-holographic-presence"
            ? "maya-holographic-presence"
            : "default",
      keyboardStyle:
        parsed.keyboardStyle && VALID_KEYBOARD_STYLES.has(parsed.keyboardStyle)
          ? parsed.keyboardStyle
          : "auto",
      keyboardKeyShape:
        parsed.keyboardKeyShape && VALID_KEYBOARD_KEY_SHAPES.has(parsed.keyboardKeyShape)
          ? parsed.keyboardKeyShape
          : "auto",
      keyboardAutocorrect:
        typeof parsed.keyboardAutocorrect === "boolean"
          ? parsed.keyboardAutocorrect
          : true,
      keyboardPressEffect:
        typeof parsed.keyboardPressEffect === "boolean"
          ? parsed.keyboardPressEffect
          : true,
      keyboardSnippets: normalizeKeyboardSnippets(parsed.keyboardSnippets),
      keyboardNightAdaptive:
        typeof parsed.keyboardNightAdaptive === "boolean"
          ? parsed.keyboardNightAdaptive
          : false,
      keyboardNightStyle: isNonAutoKeyboardStyle(parsed.keyboardNightStyle)
        ? parsed.keyboardNightStyle
        : "obsidiana-stealth",
      keyboardAppRules: normalizeKeyboardAppRules(parsed.keyboardAppRules),
      gestures: normalizeGesturesConfig(parsed.gestures),
      hudAccent: normalizeHudAccentConfig(parsed.hudAccent),
      iconPack:
        parsed.iconPack &&
        parsed.iconPack !== "luna-holographic" &&
        parsed.iconPack !== "maya-ceramic-gold"
          ? parsed.iconPack
          : DEFAULT_LAUNCHER_STATE.iconPack,
      wallpaperId: parsed.wallpaperId || DEFAULT_LAUNCHER_STATE.wallpaperId,
      customWallpaperUrl: parsed.customWallpaperUrl,
      panelOpacity:
        typeof parsed.panelOpacity === "number"
          ? parsed.panelOpacity
          : DEFAULT_LAUNCHER_STATE.panelOpacity,
      recentPackages: Array.isArray(parsed.recentPackages)
        ? parsed.recentPackages
        : DEFAULT_LAUNCHER_STATE.recentPackages,
      transition: normalizeTransitionConfig(parsed.transition),
    };
  } catch {
    return DEFAULT_LAUNCHER_STATE;
  }
}

export function useLifecycleAnimation(isTopDrawerOpen: boolean) {
  const [isAppInFocus, setIsAppInFocus] = useState<boolean>(() => {
    if (typeof document === "undefined") return true;
    return document.visibilityState === "visible";
  });

  useEffect(() => {
    const syncLifecycleFocus = () => {
      setIsAppInFocus(document.visibilityState === "visible");
    };
    const handleWindowFocus = () => {
      setIsAppInFocus(document.visibilityState === "visible");
    };
    const handleWindowBlur = () => {
      setIsAppInFocus(false);
    };

    document.addEventListener("visibilitychange", syncLifecycleFocus);
    window.addEventListener("focus", handleWindowFocus);
    window.addEventListener("blur", handleWindowBlur);

    return () => {
      document.removeEventListener("visibilitychange", syncLifecycleFocus);
      window.removeEventListener("focus", handleWindowFocus);
      window.removeEventListener("blur", handleWindowBlur);
    };
  }, []);

  const isCoreAnimationPaused = !isAppInFocus || isTopDrawerOpen;
  return {
    isAppInFocus,
    isCoreAnimationPaused,
    isCoreAnimationActive: !isCoreAnimationPaused,
  };
}

export default function App() {
  const [state, setState] = useState<LauncherPersistedState>(loadInitialState);
  const [isEditMode, setIsEditMode] = useState(false);
  const [isTopDrawerOpen, setIsTopDrawerOpen] = useState(false);
  const { isCoreAnimationPaused } = useLifecycleAnimation(isTopDrawerOpen);
  const [workspaceTab, setWorkspaceTab] = useState<WorkspaceTab>("personalizacao");
  const [mobileSection, setMobileSection] = useState<"launcher" | WorkspaceTab>(
    "launcher"
  );

  useEffect(() => {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch {
      // Ignore storage quota errors on large custom images
    }
  }, [state]);

  const handleAssignSlot = (slotId: SlotId, packageName: string) => {
    setState((prev) => ({
      ...prev,
      slots: {
        ...prev.slots,
        [slotId]: {
          slotId,
          packageName,
          customIconDataUrl: undefined,
          customLabel: undefined,
        },
      },
    }));
  };

  const handleRemoveSlot = (slotId: SlotId) => {
    setState((prev) => ({
      ...prev,
      slots: {
        ...prev.slots,
        [slotId]: { slotId, packageName: null },
      },
    }));
  };

  const handleSwapSlots = (a: SlotId, b: SlotId) => {
    if (a === b) return;
    setState((prev) => {
      const slotA = prev.slots[a] || { slotId: a, packageName: null };
      const slotB = prev.slots[b] || { slotId: b, packageName: null };
      return {
        ...prev,
        slots: {
          ...prev.slots,
          [a]: { ...slotB, slotId: a },
          [b]: { ...slotA, slotId: b },
        },
      };
    });
  };

  const handleSetCustomIcon = (slotId: SlotId, dataUrl: string) => {
    setState((prev) => ({
      ...prev,
      slots: {
        ...prev.slots,
        [slotId]: {
          ...(prev.slots[slotId] || { slotId, packageName: null }),
          customIconDataUrl: dataUrl,
        },
      },
    }));
  };

  const handleRenameSlot = (slotId: SlotId, customLabel: string) => {
    const trimmed = customLabel.trim();
    setState((prev) => ({
      ...prev,
      slots: {
        ...prev.slots,
        [slotId]: {
          ...(prev.slots[slotId] || { slotId, packageName: null }),
          customLabel: trimmed.length > 0 ? trimmed : undefined,
        },
      },
    }));
  };

  const handleLaunchApp = (app: InstalledAppItem) => {
    setState((prev) => ({
      ...prev,
      recentPackages: [
        app.packageName,
        ...prev.recentPackages.filter((p) => p !== app.packageName),
      ].slice(0, 8),
    }));
  };

  const handleSelectTheme = (themeId: LauncherThemeId) => {
    setState((prev) => {
      if (themeId === "luna-entre-luz-e-sombra") {
        return {
          ...prev,
          themeId,
          wallpaperId: "luna-shadow-light",
          panelOpacity: 40,
        };
      }
      if (themeId === "maya-holographic-presence") {
        return {
          ...prev,
          themeId,
          wallpaperId: "maya-holographic-presence",
          panelOpacity: 62,
        };
      }
      return {
        ...prev,
        themeId: "default",
        wallpaperId:
          prev.wallpaperId === "luna-shadow-light" ||
          prev.wallpaperId === "maya-holographic-presence"
            ? "ref-horizon"
            : prev.wallpaperId,
        iconPack:
          prev.iconPack === "luna-holographic" ||
          prev.iconPack === "maya-ceramic-gold"
            ? "hilm-artifacts"
            : prev.iconPack,
        panelOpacity: prev.panelOpacity <= 45 ? 78 : prev.panelOpacity,
      };
    });
  };

  const handleSelectIconPack = (iconPack: IconPackId) => {
    setState((prev) => ({ ...prev, iconPack }));
  };

  const handleSelectWallpaper = (wallpaperId: WallpaperId, customUrl?: string) => {
    setState((prev) => ({
      ...prev,
      wallpaperId,
      themeId:
        wallpaperId === "luna-shadow-light"
          ? "luna-entre-luz-e-sombra"
          : wallpaperId === "maya-holographic-presence"
            ? "maya-holographic-presence"
            : prev.themeId,
      customWallpaperUrl:
        wallpaperId === "custom" ? customUrl : prev.customWallpaperUrl,
    }));
  };

  const handleChangeOpacity = (panelOpacity: number) => {
    setState((prev) => ({ ...prev, panelOpacity }));
  };

  const handleUpdateTransition = (transition: TransitionConfig) => {
    setState((prev) => ({
      ...prev,
      transition: normalizeTransitionConfig(transition, prev.transition),
    }));
  };

  const handleSelectKeyboardStyle = (keyboardStyle: KeyboardStyleId) => {
    setState((prev) => ({ ...prev, keyboardStyle }));
  };

  const handleSelectKeyboardKeyShape = (keyboardKeyShape: KeyboardKeyShapeId) => {
    setState((prev) => ({ ...prev, keyboardKeyShape }));
  };

  const handleToggleKeyboardAutocorrect = (keyboardAutocorrect: boolean) => {
    setState((prev) => ({ ...prev, keyboardAutocorrect }));
  };

  const handleToggleKeyboardPressEffect = (keyboardPressEffect: boolean) => {
    setState((prev) => ({ ...prev, keyboardPressEffect }));
  };

  const handleUpdateKeyboardSnippets = (keyboardSnippets: HilmKeyboardSnippet[]) => {
    setState((prev) => ({ ...prev, keyboardSnippets }));
  };

  const handleUpdateKeyboardAdaptive = (patch: {
    keyboardNightAdaptive?: boolean;
    keyboardNightStyle?: Exclude<KeyboardStyleId, "auto">;
    keyboardAppRules?: Record<string, Exclude<KeyboardStyleId, "auto">>;
  }) => {
    setState((prev) => ({ ...prev, ...patch }));
  };

  const handleUpdateGestures = (gestures: LauncherGesturesConfig) => {
    setState((prev) => ({ ...prev, gestures }));
  };

  const handleUpdateHudAccent = (hudAccent: HudAccentConfig) => {
    setState((prev) => ({ ...prev, hudAccent }));
  };

  const handleResetState = () => {
    setState(DEFAULT_LAUNCHER_STATE);
    setIsEditMode(false);
    setIsTopDrawerOpen(false);
  };

  const handleImportState = (imported: Partial<LauncherPersistedState>) => {
    setState((prev) => ({
      slots: normalizeSlots(
        (imported.slots || prev.slots) as Record<string, Partial<ShortcutSlotConfig> | undefined>,
        prev.slots
      ),
      themeId:
        imported.themeId === "luna-entre-luz-e-sombra"
          ? "luna-entre-luz-e-sombra"
          : imported.themeId === "maya-holographic-presence"
            ? "maya-holographic-presence"
            : imported.themeId === "default"
              ? "default"
              : prev.themeId,
      keyboardStyle:
        imported.keyboardStyle && VALID_KEYBOARD_STYLES.has(imported.keyboardStyle)
          ? imported.keyboardStyle
          : prev.keyboardStyle,
      keyboardKeyShape:
        imported.keyboardKeyShape && VALID_KEYBOARD_KEY_SHAPES.has(imported.keyboardKeyShape)
          ? imported.keyboardKeyShape
          : prev.keyboardKeyShape,
      keyboardAutocorrect:
        typeof imported.keyboardAutocorrect === "boolean"
          ? imported.keyboardAutocorrect
          : prev.keyboardAutocorrect,
      keyboardPressEffect:
        typeof imported.keyboardPressEffect === "boolean"
          ? imported.keyboardPressEffect
          : prev.keyboardPressEffect,
      keyboardSnippets:
        imported.keyboardSnippets !== undefined
          ? normalizeKeyboardSnippets(
              imported.keyboardSnippets,
              prev.keyboardSnippets ?? DEFAULT_KEYBOARD_SNIPPETS
            )
          : prev.keyboardSnippets ?? DEFAULT_KEYBOARD_SNIPPETS,
      keyboardNightAdaptive:
        typeof imported.keyboardNightAdaptive === "boolean"
          ? imported.keyboardNightAdaptive
          : prev.keyboardNightAdaptive ?? false,
      keyboardNightStyle: isNonAutoKeyboardStyle(imported.keyboardNightStyle)
        ? imported.keyboardNightStyle
        : prev.keyboardNightStyle ?? "obsidiana-stealth",
      keyboardAppRules:
        imported.keyboardAppRules !== undefined
          ? normalizeKeyboardAppRules(imported.keyboardAppRules, prev.keyboardAppRules ?? {})
          : prev.keyboardAppRules ?? {},
      gestures: normalizeGesturesConfig(
        imported.gestures,
        prev.gestures ?? DEFAULT_GESTURES_CONFIG
      ),
      hudAccent: normalizeHudAccentConfig(
        imported.hudAccent,
        prev.hudAccent ?? DEFAULT_HUD_ACCENT_CONFIG
      ),
      iconPack:
        imported.iconPack &&
        imported.iconPack !== "luna-holographic" &&
        imported.iconPack !== "maya-ceramic-gold"
          ? imported.iconPack
          : prev.iconPack === "luna-holographic" ||
              prev.iconPack === "maya-ceramic-gold"
            ? DEFAULT_LAUNCHER_STATE.iconPack
            : prev.iconPack,
      wallpaperId: imported.wallpaperId || prev.wallpaperId,
      customWallpaperUrl: imported.customWallpaperUrl ?? prev.customWallpaperUrl,
      panelOpacity:
        typeof imported.panelOpacity === "number"
          ? Math.max(25, Math.min(95, imported.panelOpacity))
          : prev.panelOpacity,
      recentPackages: Array.isArray(imported.recentPackages)
        ? imported.recentPackages.slice(0, 8)
        : prev.recentPackages,
      transition: normalizeTransitionConfig(imported.transition, prev.transition),
    }));
  };

  const handleNavClick = (target: "launcher" | WorkspaceTab) => {
    setMobileSection(target);
    if (target !== "launcher") {
      setWorkspaceTab(target);
    }
  };

  return (
    <div className="min-h-screen flex flex-col bg-[#05080D] text-slate-100">
      {/* Top Bar Contract: 3 zones separated by gap-8 */}
      <header className="sticky top-0 z-40 border-b border-slate-800/90 bg-[#060A11]/95 backdrop-blur-md">
        <div className="max-w-[1440px] mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-8">
          <a
            href="#top"
            className="font-display text-lg font-bold tracking-wide text-slate-100 whitespace-nowrap shrink-0"
          >
            Nosso Universo
          </a>

          <nav
            aria-label="Navegação principal"
            className="hidden md:flex items-center gap-6 text-sm font-medium text-slate-400"
          >
            <button
              type="button"
              onClick={() => handleNavClick("launcher")}
              className={`hover:text-slate-100 transition-colors whitespace-nowrap shrink-0 cursor-pointer md:hidden ${
                mobileSection === "launcher" ? "text-cyan-300" : ""
              }`}
            >
              Launcher
            </button>
            <button
              type="button"
              onClick={() => handleNavClick("personalizacao")}
              className={`hover:text-slate-100 transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                workspaceTab === "personalizacao"
                  ? "text-cyan-300 underline underline-offset-8 decoration-cyan-400/70"
                  : ""
              }`}
            >
              Personalização
            </button>
            <button
              type="button"
              onClick={() => handleNavClick("androidide")}
              className={`hover:text-slate-100 transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                workspaceTab === "androidide"
                  ? "text-cyan-300 underline underline-offset-8 decoration-cyan-400/70"
                  : ""
              }`}
            >
              Projeto AndroidIDE
            </button>
            <button
              type="button"
              onClick={() => handleNavClick("criterios")}
              className={`hover:text-slate-100 transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                workspaceTab === "criterios"
                  ? "text-cyan-300 underline underline-offset-8 decoration-cyan-400/70"
                  : ""
              }`}
            >
              Critérios
            </button>
          </nav>

          <div className="flex items-center shrink-0">
            <a
              href="/api/android-project/download-zip"
              download="NossoUniversoLauncher-AndroidIDE.zip"
              className="px-4 py-2 rounded-lg bg-cyan-500 hover:bg-cyan-400 text-slate-950 text-xs font-semibold flex items-center gap-2 whitespace-nowrap shrink-0 transition-colors"
            >
              <Download className="w-4 h-4" />
              <span>Baixar ZIP</span>
            </a>
          </div>
        </div>

        {/* Mobile Section Switcher */}
        <div className="flex md:hidden items-center gap-1 px-4 pb-2.5 overflow-x-auto">
          {(
            [
              { id: "launcher", label: "Launcher" },
              { id: "personalizacao", label: "Personalização" },
              { id: "androidide", label: "AndroidIDE" },
              { id: "criterios", label: "Critérios" },
            ] as const
          ).map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => handleNavClick(tab.id)}
              className={`px-3 py-1.5 rounded-md text-xs font-medium whitespace-nowrap shrink-0 transition-colors ${
                mobileSection === tab.id
                  ? "bg-cyan-500/15 text-cyan-300 border border-cyan-400/40"
                  : "text-slate-400 bg-slate-900/70"
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>
      </header>

      {/* Main Split Studio Layout */}
      <main
        id="top"
        className="flex-1 max-w-[1440px] w-full mx-auto px-4 sm:px-6 py-6 grid grid-cols-1 lg:grid-cols-12 gap-6 items-start"
      >
        {/* Left Stage: Interactive Smartphone Launcher */}
        <section
          aria-label="Preview interativo do Nosso Universo Launcher"
          className={`lg:col-span-5 xl:col-span-4 flex flex-col items-center ${
            mobileSection === "launcher" ? "flex" : "hidden lg:flex"
          }`}
        >
          <LauncherPhonePreview
            state={state}
            isEditMode={isEditMode}
            isCoreAnimationPaused={isCoreAnimationPaused}
            topDrawerOpen={isTopDrawerOpen}
            onTopDrawerOpenChange={setIsTopDrawerOpen}
            onToggleEditMode={setIsEditMode}
            onAssignSlot={handleAssignSlot}
            onRemoveSlot={handleRemoveSlot}
            onSwapSlots={handleSwapSlots}
            onSetCustomIcon={handleSetCustomIcon}
            onRenameSlot={handleRenameSlot}
            onLaunchApp={handleLaunchApp}
            onOpenCustomization={() => handleNavClick("personalizacao")}
          />
          <p className="mt-3 text-xs text-slate-400 text-center max-w-[340px]">
            Toque nas abas laterais para abrir as gavetas; deslize para cima ou toque duas vezes no fundo para abrir o Comando HILM.
          </p>
        </section>

        {/* Right Stage: Customization, Real AndroidIDE Project & Acceptance Criteria */}
        <section
          aria-label="Estúdio de configuração e código AndroidIDE"
          className={`lg:col-span-7 xl:col-span-8 lg:h-[780px] ${
            mobileSection !== "launcher" ? "block" : "hidden lg:block"
          }`}
        >
          <StudioWorkspacePanel
            activeTab={workspaceTab}
            onChangeTab={(tab) => {
              setWorkspaceTab(tab);
              setMobileSection(tab);
            }}
            state={state}
            isEditMode={isEditMode}
            onToggleEditMode={setIsEditMode}
            onSelectTheme={handleSelectTheme}
            onSelectKeyboardStyle={handleSelectKeyboardStyle}
            onSelectKeyboardKeyShape={handleSelectKeyboardKeyShape}
            onToggleKeyboardAutocorrect={handleToggleKeyboardAutocorrect}
            onToggleKeyboardPressEffect={handleToggleKeyboardPressEffect}
            onUpdateKeyboardSnippets={handleUpdateKeyboardSnippets}
            onUpdateKeyboardAdaptive={handleUpdateKeyboardAdaptive}
            onUpdateGestures={handleUpdateGestures}
            onUpdateHudAccent={handleUpdateHudAccent}
            onSelectIconPack={handleSelectIconPack}
            onSelectWallpaper={handleSelectWallpaper}
            onChangeOpacity={handleChangeOpacity}
            onUpdateTransition={handleUpdateTransition}
            onImportState={handleImportState}
            onResetState={handleResetState}
          />
        </section>
      </main>
    </div>
  );
}
