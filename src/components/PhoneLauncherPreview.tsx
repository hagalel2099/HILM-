import { useEffect, useMemo, useState } from "react";
import {
  Activity,
  BatteryCharging,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  Cpu,
  FolderOpen,
  Grid2x2,
  Pause,
  Pencil,
  Play,
  RefreshCw,
  Search,
  SkipBack,
  SkipForward,
  Sparkles,
  Wifi,
  X,
} from "lucide-react";
import type {
  AppCategory,
  CommandHudResult,
  InstalledAppItem,
  LauncherConfigState,
  SlotItem,
  SlotPosition,
} from "../types/launcher";
import {
  evaluateCommandHud,
  KEYBOARD_SHAPES,
  KEYBOARD_STYLES,
  SAMPLE_APPS,
  THEME_PRESETS,
  TRANSITION_EFFECTS,
} from "../data/launcherData";
import { AppGlyph } from "./AppGlyph";
import { HilmCoreView } from "./HilmCoreView";

interface PhoneLauncherPreviewProps {
  config: LauncherConfigState;
  editMode: boolean;
  onToggleEditMode: () => void;
  onSwapSlots: (a: SlotPosition, b: SlotPosition) => void;
  onLogEvent: (msg: string) => void;
  onOpenOtaTab: () => void;
}

const SAMPLE_TRACKS = [
  { title: "Nebula Pulse (HILM Mix)", artist: "Núcleo Synth", app: "Spotify" },
  { title: "Orbital Horizon", artist: "Luna & Maya", app: "Spotify" },
  { title: "Midnight Telemetry", artist: "Íris Lumen", app: "YouTube" },
];

const KEYBOARD_ROWS = [
  ["q", "w", "e", "r", "t", "y", "u", "i", "o", "p"],
  ["a", "s", "d", "f", "g", "h", "j", "k", "l", "ç"],
  ["z", "x", "c", "v", "b", "n", "m", "%", "+"],
];

export function PhoneLauncherPreview({
  config,
  editMode,
  onToggleEditMode,
  onSwapSlots,
  onLogEvent,
  onOpenOtaTab,
}: PhoneLauncherPreviewProps) {
  const theme = THEME_PRESETS[config.themeId];
  const primaryHex = config.customColorsEnabled ? config.primaryHex : theme.primaryHex;
  const secondaryHex = config.customColorsEnabled ? config.secondaryHex : theme.secondaryHex;

  const [now, setNow] = useState(() => new Date());
  const [topOpen, setTopOpen] = useState(false);
  const [leftOpen, setLeftOpen] = useState(false);
  const [rightOpen, setRightOpen] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [telemetryOpen, setTelemetryOpen] = useState(false);
  const [otaPopoverOpen, setOtaPopoverOpen] = useState(false);
  const [activeFolderSlot, setActiveFolderSlot] = useState<SlotItem | null>(null);
  const [swapSource, setSwapSource] = useState<SlotPosition | null>(null);

  const [isPlaying, setIsPlaying] = useState(true);
  const [trackIndex, setTrackIndex] = useState(0);
  const [query, setQuery] = useState("");
  const [categoryFilter, setCategoryFilter] = useState<AppCategory>("all");
  const [recentPackages, setRecentPackages] = useState<string[]>([
    "com.whatsapp",
    "com.nu.production",
    "com.itsaky.androidide",
    "com.spotify.music",
    "com.android.chrome",
  ]);
  const [launchingApp, setLaunchingApp] = useState<InstalledAppItem | null>(null);

  useEffect(() => {
    const id = window.setInterval(() => setNow(new Date()), 15000);
    return () => window.clearInterval(id);
  }, []);

  const appsByPackage = useMemo(() => {
    const map = new Map<string, InstalledAppItem>();
    for (const app of SAMPLE_APPS) {
      map.set(app.packageName, app);
    }
    return map;
  }, []);

  const totalNotifications = useMemo(
    () => SAMPLE_APPS.reduce((sum, app) => sum + app.notifications, 0),
    [],
  );

  const hudResults = useMemo(
    () =>
      evaluateCommandHud(
        query,
        SAMPLE_APPS,
        config.customAliases,
        config.hiddenPackages,
      ),
    [query, config.customAliases, config.hiddenPackages],
  );

  const filteredDrawerApps = useMemo(() => {
    return SAMPLE_APPS.filter((app) => {
      if (config.hiddenPackages.includes(app.packageName)) return false;
      if (categoryFilter !== "all" && app.category !== categoryFilter) return false;
      return true;
    });
  }, [categoryFilter, config.hiddenPackages]);

  const resolvedKbStyle = useMemo(() => {
    if (config.keyboardStyle !== "auto") {
      return (
        KEYBOARD_STYLES.find((s) => s.id === config.keyboardStyle) ??
        KEYBOARD_STYLES[0]
      );
    }
    const map: Record<string, string> = {
      default: "hilm_classic",
      luna: "luna_holo",
      maya: "maya_ceramic",
      iris: "iris_lumen",
    };
    return (
      KEYBOARD_STYLES.find((s) => s.id === map[config.themeId]) ??
      KEYBOARD_STYLES[0]
    );
  }, [config.keyboardStyle, config.themeId]);

  const kbRadiusClass =
    KEYBOARD_SHAPES.find((s) => s.id === config.keyboardShape)?.radiusClass ??
    "rounded-md";

  const panelBgAlpha = Math.max(0.25, Math.min(0.95, config.hudOpacity / 100));
  const glowSpread = Math.round((config.hudGlow / 100) * 16);

  const launchApp = (app: InstalledAppItem) => {
    setLaunchingApp(app);
    setDrawerOpen(false);
    setActiveFolderSlot(null);
    setRecentPackages((prev) => [
      app.packageName,
      ...prev.filter((p) => p !== app.packageName),
    ].slice(0, 5));
    const effectName =
      TRANSITION_EFFECTS.find((e) => e.id === config.transitionEffect)?.name ??
      "Portal Holográfico";
    onLogEvent(`Abrindo ${app.label} via ${effectName} (${config.transitionDurationMs} ms)`);
    window.setTimeout(() => setLaunchingApp(null), Math.max(420, config.transitionDurationMs + 280));
  };

  const executeHudResult = (result: CommandHudResult) => {
    if (result.kind === "app" && result.app) {
      launchApp(result.app);
      return;
    }
    if (result.kind === "math" && result.copyValue) {
      navigator.clipboard?.writeText(result.copyValue).catch(() => {});
      onLogEvent(`Calculadora HILM: ${result.title} (copiado para transferência)`);
      return;
    }
    onLogEvent(`Command HUD executado: ${result.title}`);
    setDrawerOpen(false);
  };

  const handleSlotPress = (slot: SlotItem) => {
    if (editMode) {
      if (!swapSource) {
        setSwapSource(slot.position);
        onLogEvent(`Slot ${slot.position} selecionado — toque em outro slot para trocar`);
      } else {
        if (swapSource !== slot.position) {
          onSwapSlots(swapSource, slot.position);
          onLogEvent(`Slots trocados: ${swapSource} <-> ${slot.position}`);
        }
        setSwapSource(null);
      }
      return;
    }

    if (slot.type === "folder") {
      setActiveFolderSlot(slot);
      onLogEvent(`Pasta "${slot.folderTitle ?? "Pasta"}" aberta`);
      return;
    }
    if (slot.type === "app" && slot.packageName) {
      const app = appsByPackage.get(slot.packageName);
      if (app) launchApp(app);
    }
  };

  const renderSlotTile = (pos: SlotPosition, compact = false) => {
    const slot = config.slots[pos];
    const isSwapSelected = editMode && swapSource === pos;

    if (slot.type === "empty") {
      return (
        <button
          key={pos}
          type="button"
          onClick={() => handleSlotPress(slot)}
          title={`${pos} (Vazio)`}
          className={`${compact ? "w-10 h-10" : "w-11 h-11"} rounded-xl border border-dashed flex items-center justify-center transition-colors cursor-pointer ${
            isSwapSelected
              ? "border-amber-400 bg-amber-500/20"
              : "border-slate-600/60 bg-slate-950/35 hover:border-slate-400/70"
          }`}
        >
          <span className="text-[10px] font-mono text-slate-500">
            {editMode ? "+" : "·"}
          </span>
        </button>
      );
    }

    if (slot.type === "folder") {
      const folderApps = (slot.folderPackages ?? [])
        .map((p) => appsByPackage.get(p))
        .filter((a): a is InstalledAppItem => Boolean(a));
      const folderNotifs = folderApps.reduce((s, a) => s + a.notifications, 0);

      return (
        <button
          key={pos}
          type="button"
          onClick={() => handleSlotPress(slot)}
          title={slot.folderTitle ?? "Pasta"}
          className={`relative ${compact ? "w-10 h-10" : "w-11 h-11"} rounded-xl border flex flex-col items-center justify-center p-1 transition-transform active:scale-95 cursor-pointer ${
            isSwapSelected ? "ring-2 ring-amber-400" : ""
          }`}
          style={{
            backgroundColor: `rgba(8, 15, 29, ${panelBgAlpha})`,
            borderColor: `${primaryHex}66`,
          }}
        >
          <div className="grid grid-cols-2 gap-0.5 w-7 h-7">
            {folderApps.slice(0, 4).map((fa) => (
              <div key={fa.packageName} className="flex items-center justify-center">
                <AppGlyph app={fa} iconPack={config.iconPack} sizeClass="w-3 h-3" />
              </div>
            ))}
          </div>
          {folderNotifs > 0 && (
            <span
              className="absolute -top-1 -right-1 min-w-4 h-4 px-1 rounded-full text-[9px] font-mono font-bold tabular-nums text-slate-950 flex items-center justify-center"
              style={{ backgroundColor: secondaryHex }}
            >
              {folderNotifs}
            </span>
          )}
        </button>
      );
    }

    const app = slot.packageName ? appsByPackage.get(slot.packageName) : undefined;
    if (!app) return null;

    return (
      <button
        key={pos}
        type="button"
        onClick={() => handleSlotPress(slot)}
        title={slot.customLabel ?? app.label}
        className={`relative ${compact ? "w-10 h-10" : "w-11 h-11"} rounded-xl border flex items-center justify-center transition-transform active:scale-95 cursor-pointer ${
          isSwapSelected ? "ring-2 ring-amber-400" : ""
        }`}
        style={{
          backgroundColor: `rgba(8, 15, 29, ${panelBgAlpha * 0.88})`,
          borderColor: editMode ? `${secondaryHex}aa` : `${primaryHex}44`,
          boxShadow: glowSpread > 0 ? `0 0 ${Math.round(glowSpread * 0.6)}px ${primaryHex}22` : undefined,
        }}
      >
        <AppGlyph
          app={app}
          iconPack={config.iconPack}
          sizeClass={compact ? "w-6 h-6" : "w-7 h-7"}
        />
        {app.notifications > 0 && (
          <span
            className="absolute -top-1 -right-1 min-w-4 h-4 px-1 rounded-full text-[9px] font-mono font-bold tabular-nums text-slate-950 flex items-center justify-center"
            style={{ backgroundColor: secondaryHex }}
          >
            {app.notifications}
          </span>
        )}
      </button>
    );
  };

  const track = SAMPLE_TRACKS[trackIndex];
  const timeLabel = now.toLocaleTimeString("pt-BR", {
    hour: "2-digit",
    minute: "2-digit",
  });
  const dateLabel = now.toLocaleDateString("pt-BR", {
    weekday: "short",
    day: "2-digit",
    month: "short",
  });

  return (
    <div className="flex flex-col items-center w-full">
      {/* Device Bezel */}
      <div className="relative w-full max-w-[356px] h-[640px] sm:h-[700px] rounded-[40px] bg-[#0A0E17] p-2.5 border border-slate-700/80 shadow-[0_24px_60px_rgba(0,0,0,0.85)] select-none">
        {/* Top Speaker Notch */}
        <div className="absolute top-3.5 left-1/2 -translate-x-1/2 z-20 flex items-center gap-2 px-3 py-1 rounded-full bg-black/80 border border-slate-800">
          <span className="w-8 h-1 rounded-full bg-slate-700" />
          <span className="w-2 h-2 rounded-full bg-slate-800 border border-slate-700" />
        </div>

        {/* Screen */}
        <div className="relative w-full h-full rounded-[32px] overflow-hidden bg-[#050811] flex flex-col justify-between">
          {/* Theme Wallpaper */}
          <img
            src={theme.wallpaperUrl}
            alt={theme.name}
            className="absolute inset-0 w-full h-full object-cover object-center transition-opacity duration-300"
          />
          <div
            className="absolute inset-0 pointer-events-none"
            style={{
              background:
                config.themeId === "luna"
                  ? "linear-gradient(180deg, rgba(4,9,20,0.52) 0%, rgba(4,9,20,0.18) 50%, rgba(4,9,20,0.72) 100%)"
                  : "linear-gradient(180deg, rgba(4,8,17,0.62) 0%, rgba(4,8,17,0.22) 48%, rgba(4,8,17,0.78) 100%)",
            }}
          />

          {/* Iris Hologram Scan Grid Overlay */}
          {config.themeId === "iris" && (
            <div
              aria-hidden="true"
              className="absolute inset-0 pointer-events-none opacity-25"
              style={{
                backgroundImage: `radial-gradient(circle at 68% 58%, ${primaryHex}33 0%, transparent 45%), linear-gradient(transparent 95%, ${secondaryHex}30 100%)`,
                backgroundSize: "100% 100%, 100% 18px",
              }}
            />
          )}

          {/* Top Status + HUD Frame Rails */}
          <div className="relative z-20 pt-7 px-3.5">
            <div className="flex items-center justify-between text-[11px] font-mono tabular-nums text-slate-200 mb-2">
              <span>{timeLabel}</span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={onToggleEditMode}
                  title="Alternar Modo de Edição dos 19 Slots"
                  className={`px-1.5 py-0.5 rounded border text-[10px] flex items-center gap-1 cursor-pointer transition-colors ${
                    editMode
                      ? "bg-amber-500/20 border-amber-400 text-amber-200"
                      : "bg-slate-950/60 border-slate-700/70 text-slate-300 hover:text-white"
                  }`}
                >
                  <Pencil className="w-2.5 h-2.5" />
                  {editMode ? "Editando" : "HUD"}
                </button>
                <Wifi className="w-3.5 h-3.5 text-cyan-300" />
                <span>86%</span>
              </div>
            </div>

            {/* Widgets Row */}
            {(config.showClockWidget || config.showBatteryWidget) && (
              <div
                className="rounded-xl border px-3 py-2 flex items-center justify-between mb-1.5"
                style={{
                  backgroundColor: `rgba(7, 13, 25, ${panelBgAlpha})`,
                  borderColor: `${primaryHex}44`,
                  boxShadow: glowSpread > 0 ? `0 0 ${glowSpread}px ${primaryHex}26` : undefined,
                }}
              >
                {config.showClockWidget ? (
                  <div>
                    <div className="text-lg font-display font-bold leading-none tabular-nums text-white">
                      {timeLabel}
                    </div>
                    <div className="text-[10px] uppercase tracking-wider text-slate-400 mt-0.5">
                      {dateLabel}
                    </div>
                  </div>
                ) : (
                  <div className="text-[11px] font-mono text-slate-300">NÚCLEO HILM</div>
                )}

                {config.showBatteryWidget && (
                  <div className="flex items-center gap-2 text-right font-mono tabular-nums">
                    <div>
                      <div className="text-xs font-semibold" style={{ color: primaryHex }}>
                        86% · 31.4°C
                      </div>
                      <div className="text-[10px] text-slate-400">Nominal · 120Hz</div>
                    </div>
                    <BatteryCharging className="w-4 h-4" style={{ color: secondaryHex }} />
                  </div>
                )}
              </div>
            )}

            {/* Media Deck Widget */}
            {config.showMediaWidget && (
              <div
                className="rounded-xl border px-2.5 py-1.5 flex items-center justify-between gap-2 mb-1.5"
                style={{
                  backgroundColor: `rgba(7, 13, 25, ${panelBgAlpha})`,
                  borderColor: `${primaryHex}38`,
                }}
              >
                <div className="min-w-0">
                  <div className="text-[11px] font-medium text-slate-100 truncate">
                    {track.title}
                  </div>
                  <div className="text-[10px] text-slate-400 truncate">
                    {track.artist} · {track.app}
                  </div>
                </div>
                <div className="flex items-center gap-1 shrink-0">
                  <button
                    type="button"
                    aria-label="Faixa anterior"
                    onClick={() =>
                      setTrackIndex((i) => (i - 1 + SAMPLE_TRACKS.length) % SAMPLE_TRACKS.length)
                    }
                    className="p-1 rounded hover:bg-white/10 text-slate-300 cursor-pointer"
                  >
                    <SkipBack className="w-3.5 h-3.5" />
                  </button>
                  <button
                    type="button"
                    aria-label={isPlaying ? "Pausar" : "Tocar"}
                    onClick={() => setIsPlaying((p) => !p)}
                    className="p-1 rounded bg-white/10 text-white cursor-pointer"
                  >
                    {isPlaying ? (
                      <Pause className="w-3.5 h-3.5" />
                    ) : (
                      <Play className="w-3.5 h-3.5" />
                    )}
                  </button>
                  <button
                    type="button"
                    aria-label="Próxima faixa"
                    onClick={() => setTrackIndex((i) => (i + 1) % SAMPLE_TRACKS.length)}
                    className="p-1 rounded hover:bg-white/10 text-slate-300 cursor-pointer"
                  >
                    <SkipForward className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>
            )}

            {/* Top Drawer Trigger & Expandable 5 Slots */}
            <div className="flex flex-col items-center">
              {topOpen && (
                <div
                  className="w-full rounded-xl border p-2 grid grid-cols-5 gap-1.5 mb-1"
                  style={{
                    backgroundColor: `rgba(6, 12, 24, ${Math.min(0.95, panelBgAlpha + 0.1)})`,
                    borderColor: `${primaryHex}66`,
                  }}
                >
                  {(["TOP_1", "TOP_2", "TOP_3", "TOP_4", "TOP_5"] as SlotPosition[]).map((pos) =>
                    renderSlotTile(pos, true),
                  )}
                </div>
              )}
              <button
                type="button"
                onClick={() => setTopOpen((o) => !o)}
                className="px-3 py-0.5 rounded-full border text-[10px] font-mono flex items-center gap-1 cursor-pointer transition-colors"
                style={{
                  backgroundColor: `rgba(6, 12, 24, ${panelBgAlpha})`,
                  borderColor: `${primaryHex}55`,
                  color: primaryHex,
                }}
              >
                {topOpen ? <ChevronUp className="w-3 h-3" /> : <ChevronDown className="w-3 h-3" />}
                <span>Gaveta Topo (5)</span>
              </button>
            </div>
          </div>

          {/* Middle Stage: Left Wing + HILM Core + Right Wing */}
          <div className="relative z-10 flex-1 flex items-center justify-center px-2">
            {/* Left Wing Pull Handle + Drawer */}
            <div className="absolute left-0 top-1/2 -translate-y-1/2 z-20 flex items-center">
              {leftOpen && (
                <div
                  className="ml-1.5 p-1.5 rounded-xl border flex flex-col gap-1.5"
                  style={{
                    backgroundColor: `rgba(6, 12, 24, ${Math.min(0.95, panelBgAlpha + 0.1)})`,
                    borderColor: `${primaryHex}66`,
                  }}
                >
                  {(["LEFT_1", "LEFT_2", "LEFT_3", "LEFT_4", "LEFT_5"] as SlotPosition[]).map((pos) =>
                    renderSlotTile(pos, true),
                  )}
                </div>
              )}
              <button
                type="button"
                aria-label="Gaveta Lateral Esquerda"
                onClick={() => setLeftOpen((o) => !o)}
                className="h-16 w-4 rounded-r-lg border border-l-0 flex items-center justify-center cursor-pointer"
                style={{
                  backgroundColor: `rgba(6, 12, 24, ${panelBgAlpha})`,
                  borderColor: `${primaryHex}66`,
                  color: primaryHex,
                }}
              >
                {leftOpen ? <ChevronLeft className="w-3 h-3" /> : <ChevronRight className="w-3 h-3" />}
              </button>
            </div>

            {/* Right Wing Pull Handle + Drawer */}
            <div className="absolute right-0 top-1/2 -translate-y-1/2 z-20 flex items-center">
              <button
                type="button"
                aria-label="Gaveta Lateral Direita"
                onClick={() => setRightOpen((o) => !o)}
                className="h-16 w-4 rounded-l-lg border border-r-0 flex items-center justify-center cursor-pointer"
                style={{
                  backgroundColor: `rgba(6, 12, 24, ${panelBgAlpha})`,
                  borderColor: `${primaryHex}66`,
                  color: primaryHex,
                }}
              >
                {rightOpen ? <ChevronRight className="w-3 h-3" /> : <ChevronLeft className="w-3 h-3" />}
              </button>
              {rightOpen && (
                <div
                  className="mr-1.5 p-1.5 rounded-xl border flex flex-col gap-1.5"
                  style={{
                    backgroundColor: `rgba(6, 12, 24, ${Math.min(0.95, panelBgAlpha + 0.1)})`,
                    borderColor: `${primaryHex}66`,
                  }}
                >
                  {(["RIGHT_1", "RIGHT_2", "RIGHT_3", "RIGHT_4", "RIGHT_5"] as SlotPosition[]).map((pos) =>
                    renderSlotTile(pos, true),
                  )}
                </div>
              )}
            </div>

            {/* Spatial Core Placement per Theme */}
            <div
              className={
                config.themeId === "luna"
                  ? "absolute bottom-2 right-5 z-20"
                  : config.themeId === "iris"
                    ? "translate-x-8 translate-y-6"
                    : ""
              }
            >
              <HilmCoreView
                themeId={config.themeId}
                primaryHex={primaryHex}
                secondaryHex={secondaryHex}
                glowPercent={config.hudGlow}
                totalNotifications={totalNotifications}
                batteryPercent={86}
                onTap={() => {
                  setOtaPopoverOpen((v) => !v);
                  setTelemetryOpen(false);
                }}
                onDoubleTap={() => {
                  setTelemetryOpen((v) => !v);
                  setOtaPopoverOpen(false);
                }}
              />
            </div>
          </div>

          {/* Bottom Dock (4 Slots + Center Drawer Button) */}
          <div className="relative z-20 px-3 pb-4">
            {editMode && (
              <div className="mb-1.5 px-2.5 py-1 rounded-lg bg-amber-500/20 border border-amber-400/60 text-[10px] text-amber-100 flex items-center justify-between">
                <span>
                  {swapSource
                    ? `Origem: ${swapSource} · Toque no destino`
                    : "Modo Edição: toque em 2 slots para trocar"}
                </span>
                <button
                  type="button"
                  onClick={() => {
                    setSwapSource(null);
                    onToggleEditMode();
                  }}
                  className="font-semibold underline cursor-pointer"
                >
                  Concluir
                </button>
              </div>
            )}

            <div
              className="rounded-2xl border px-2.5 py-2 flex items-center justify-between"
              style={{
                backgroundColor: `rgba(6, 12, 24, ${panelBgAlpha})`,
                borderColor: `${primaryHex}55`,
                boxShadow: glowSpread > 0 ? `0 0 ${glowSpread}px ${primaryHex}28` : undefined,
              }}
            >
              {renderSlotTile("DOCK_1")}
              {renderSlotTile("DOCK_2")}

              <button
                type="button"
                aria-label="Abrir Gaveta de Apps e Command HUD"
                onClick={() => setDrawerOpen(true)}
                className="w-12 h-12 rounded-2xl border flex items-center justify-center cursor-pointer transition-transform active:scale-95"
                style={{
                  backgroundColor: `${primaryHex}22`,
                  borderColor: primaryHex,
                  boxShadow: `0 0 14px ${primaryHex}44`,
                }}
              >
                <Grid2x2 className="w-5 h-5" style={{ color: primaryHex }} />
              </button>

              {renderSlotTile("DOCK_4")}
              {renderSlotTile("DOCK_5")}
            </div>
          </div>

          {/* OTA Popover Overlay (Single Tap on HILM Core) */}
          {otaPopoverOpen && (
            <div className="absolute inset-x-4 top-28 z-30 rounded-2xl bg-[#070D19]/95 border border-cyan-400/50 p-3.5 shadow-2xl">
              <div className="flex items-center justify-between mb-2">
                <div className="flex items-center gap-2">
                  <RefreshCw className="w-4 h-4 text-cyan-400" />
                  <span className="text-xs font-display font-semibold text-white">
                    Atualizador OTA · HILM
                  </span>
                </div>
                <button
                  type="button"
                  onClick={() => setOtaPopoverOpen(false)}
                  className="p-1 text-slate-400 hover:text-white cursor-pointer"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
              <p className="text-[11px] text-slate-300 leading-relaxed mb-3">
                Versão instalada: <span className="font-mono text-cyan-300">v1.0.1</span>. O toque
                único no Núcleo consulta a release privada do repositório{" "}
                <span className="font-mono text-slate-200">hagalel2099/HILM-</span> via Cloudflare Worker.
              </p>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setOtaPopoverOpen(false);
                    onOpenOtaTab();
                  }}
                  className="flex-1 py-1.5 rounded-lg bg-cyan-500 text-slate-950 font-semibold text-xs cursor-pointer hover:bg-cyan-400 transition-colors"
                >
                  Testar Worker OTA
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setOtaPopoverOpen(false);
                    setTelemetryOpen(true);
                  }}
                  className="px-3 py-1.5 rounded-lg border border-slate-700 text-xs text-slate-200 hover:bg-slate-800 cursor-pointer"
                >
                  Telemetria
                </button>
              </div>
            </div>
          )}

          {/* Live Telemetry Overlay (Double Tap on HILM Core) */}
          {telemetryOpen && (
            <div className="absolute inset-x-3.5 top-20 z-30 rounded-2xl bg-[#060B17]/95 border border-cyan-400/50 p-3.5 shadow-2xl">
              <div className="flex items-center justify-between mb-2.5">
                <div className="flex items-center gap-2">
                  <Activity className="w-4 h-4 text-cyan-400" />
                  <span className="text-xs font-display font-semibold text-white">
                    Telemetria ao Vivo (2s)
                  </span>
                </div>
                <button
                  type="button"
                  onClick={() => setTelemetryOpen(false)}
                  className="p-1 text-slate-400 hover:text-white cursor-pointer"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>

              <div className="grid grid-cols-2 gap-2 text-[11px] font-mono tabular-nums">
                <div className="rounded-lg bg-slate-900/90 border border-slate-800 p-2">
                  <div className="text-slate-400 text-[10px]">RAM DISPOSITIVO</div>
                  <div className="text-cyan-300 font-semibold">4.2 / 8.0 GB (52%)</div>
                </div>
                <div className="rounded-lg bg-slate-900/90 border border-slate-800 p-2">
                  <div className="text-slate-400 text-[10px]">CPU SYSFS (8 NÚCLEOS)</div>
                  <div className="text-amber-300 font-semibold flex items-center gap-1">
                    <Cpu className="w-3 h-3" /> 2.180 MHz
                  </div>
                </div>
                <div className="rounded-lg bg-slate-900/90 border border-slate-800 p-2">
                  <div className="text-slate-400 text-[10px]">BATERIA & TÉRMICA</div>
                  <div className="text-emerald-300 font-semibold">4.120 mV · 31.4°C</div>
                </div>
                <div className="rounded-lg bg-slate-900/90 border border-slate-800 p-2">
                  <div className="text-slate-400 text-[10px]">REDE & TELA</div>
                  <div className="text-slate-100 font-semibold">Wi-Fi 433 Mbps · 120Hz</div>
                </div>
              </div>
            </div>
          )}

          {/* Smart Folder Modal */}
          {activeFolderSlot && (
            <div className="absolute inset-0 z-30 bg-black/70 flex items-center justify-center p-5">
              <div className="w-full rounded-2xl bg-[#070D19] border border-cyan-400/50 p-4">
                <div className="flex items-center justify-between mb-3">
                  <div className="flex items-center gap-2">
                    <FolderOpen className="w-4 h-4 text-cyan-400" />
                    <span className="text-sm font-display font-semibold text-white">
                      {activeFolderSlot.folderTitle ?? "Pasta Inteligente"}
                    </span>
                  </div>
                  <button
                    type="button"
                    onClick={() => setActiveFolderSlot(null)}
                    className="p-1 text-slate-400 hover:text-white cursor-pointer"
                  >
                    <X className="w-4 h-4" />
                  </button>
                </div>

                <div className="grid grid-cols-3 gap-3">
                  {(activeFolderSlot.folderPackages ?? []).map((pkg) => {
                    const fApp = appsByPackage.get(pkg);
                    if (!fApp) return null;
                    return (
                      <button
                        key={pkg}
                        type="button"
                        onClick={() => launchApp(fApp)}
                        className="flex flex-col items-center gap-1.5 p-2 rounded-xl hover:bg-slate-800/70 cursor-pointer"
                      >
                        <AppGlyph app={fApp} iconPack={config.iconPack} sizeClass="w-9 h-9" />
                        <span className="text-[11px] text-slate-200 truncate w-full text-center">
                          {fApp.label}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            </div>
          )}

          {/* App Launch Portal / Transition Stage */}
          {launchingApp && (
            <div className="absolute inset-0 z-40 bg-[#050811]/95 flex flex-col items-center justify-center p-6 text-center">
              <div
                className="absolute w-32 h-32 rounded-full border-2 animate-hilm-portal pointer-events-none"
                style={{ borderColor: primaryHex }}
              />
              <AppGlyph app={launchingApp} iconPack={config.iconPack} sizeClass="w-16 h-16" />
              <div className="mt-4 text-base font-display font-bold text-white">
                {launchingApp.label}
              </div>
              <div className="mt-1 text-[11px] font-mono text-cyan-300">
                Transição: {TRANSITION_EFFECTS.find((e) => e.id === config.transitionEffect)?.name}
              </div>
            </div>
          )}

          {/* App Drawer + Command HUD + Integrated HILM Keyboard */}
          {drawerOpen && (
            <div className="absolute inset-0 z-30 bg-[#050914]/96 flex flex-col pt-8">
              {/* Top Search Input */}
              <div className="px-3 pb-2 border-b border-slate-800/90">
                <div className="flex items-center gap-2 rounded-xl bg-[#0B1222] border border-cyan-500/40 px-2.5 py-2">
                  <Search className="w-4 h-4 text-cyan-400 shrink-0" />
                  <input
                    type="text"
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                    placeholder="Buscar app, 15% de 240, timer 5m, zap..."
                    className="flex-1 bg-transparent text-xs text-slate-100 placeholder:text-slate-500 focus:outline-none"
                  />
                  {query && (
                    <button
                      type="button"
                      onClick={() => setQuery("")}
                      className="text-slate-400 hover:text-white cursor-pointer"
                    >
                      <X className="w-3.5 h-3.5" />
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => setDrawerOpen(false)}
                    className="px-2 py-0.5 rounded bg-slate-800 text-[10px] text-slate-200 cursor-pointer"
                  >
                    Fechar
                  </button>
                </div>

                {/* Category Filter Tabs */}
                {!query && (
                  <div className="flex items-center gap-1.5 overflow-x-auto pt-2 pb-0.5 text-[10px]">
                    {(
                      [
                        ["all", "Todos"],
                        ["communication", "Comunicação"],
                        ["media", "Mídia"],
                        ["finance", "Finanças"],
                        ["utilities", "Utilitários"],
                        ["system", "Sistema"],
                      ] as Array<[AppCategory, string]>
                    ).map(([cat, label]) => (
                      <button
                        key={cat}
                        type="button"
                        onClick={() => setCategoryFilter(cat)}
                        className={`px-2 py-1 rounded-md whitespace-nowrap shrink-0 cursor-pointer transition-colors ${
                          categoryFilter === cat
                            ? "bg-cyan-500/20 text-cyan-200 border border-cyan-400/50"
                            : "bg-slate-900 text-slate-400 border border-slate-800 hover:text-slate-200"
                        }`}
                      >
                        {label}
                      </button>
                    ))}
                  </div>
                )}
              </div>

              {/* Drawer Scroll Body */}
              <div className="flex-1 overflow-y-auto px-3 py-2.5 space-y-3">
                {query.trim() ? (
                  <div className="space-y-1.5">
                    {hudResults.length === 0 ? (
                      <div className="text-center py-6 text-xs text-slate-500">
                        Nenhum comando ou app encontrado para &ldquo;{query}&rdquo;.
                      </div>
                    ) : (
                      hudResults.map((res) => (
                        <button
                          key={res.id}
                          type="button"
                          onClick={() => executeHudResult(res)}
                          className="w-full flex items-center justify-between gap-2.5 p-2 rounded-xl bg-[#0B1222] border border-slate-800 hover:border-cyan-500/50 text-left cursor-pointer"
                        >
                          <div className="flex items-center gap-2.5 min-w-0">
                            {res.app ? (
                              <AppGlyph app={res.app} iconPack={config.iconPack} sizeClass="w-7 h-7" />
                            ) : (
                              <div className="w-7 h-7 rounded-lg bg-cyan-500/15 border border-cyan-400/40 flex items-center justify-center shrink-0">
                                <Sparkles className="w-3.5 h-3.5 text-cyan-300" />
                              </div>
                            )}
                            <div className="min-w-0">
                              <div className="text-xs font-semibold text-white truncate">
                                {res.title}
                              </div>
                              <div className="text-[10px] text-slate-400 truncate">
                                {res.subtitle}
                              </div>
                            </div>
                          </div>
                          <span className="text-[9px] font-mono px-1.5 py-0.5 rounded bg-slate-800 text-cyan-300 shrink-0">
                            {res.badge}
                          </span>
                        </button>
                      ))
                    )}
                  </div>
                ) : (
                  <>
                    {/* Recent Apps */}
                    <div>
                      <div className="text-[10px] font-mono uppercase tracking-wider text-slate-500 mb-1.5">
                        Recentes
                      </div>
                      <div className="grid grid-cols-5 gap-1.5">
                        {recentPackages.map((pkg) => {
                          const rApp = appsByPackage.get(pkg);
                          if (!rApp) return null;
                          return (
                            <button
                              key={pkg}
                              type="button"
                              onClick={() => launchApp(rApp)}
                              className="flex flex-col items-center gap-1 p-1 rounded-lg hover:bg-slate-800/70 cursor-pointer"
                            >
                              <AppGlyph app={rApp} iconPack={config.iconPack} sizeClass="w-7 h-7" />
                              <span className="text-[9px] text-slate-300 truncate w-full text-center">
                                {rApp.label}
                              </span>
                            </button>
                          );
                        })}
                      </div>
                    </div>

                    {/* All Installed Apps Grid */}
                    <div>
                      <div className="text-[10px] font-mono uppercase tracking-wider text-slate-500 mb-1.5">
                        Aplicativos ({filteredDrawerApps.length})
                      </div>
                      <div className="grid grid-cols-4 gap-2">
                        {filteredDrawerApps.map((app) => (
                          <button
                            key={app.packageName}
                            type="button"
                            onClick={() => launchApp(app)}
                            className="relative flex flex-col items-center gap-1 p-1.5 rounded-xl hover:bg-slate-800/70 cursor-pointer"
                          >
                            <AppGlyph app={app} iconPack={config.iconPack} sizeClass="w-8 h-8" />
                            <span className="text-[10px] text-slate-200 truncate w-full text-center">
                              {app.label}
                            </span>
                            {app.notifications > 0 && (
                              <span
                                className="absolute top-1 right-2 min-w-3.5 h-3.5 px-1 rounded-full text-[8px] font-mono font-bold text-slate-950 flex items-center justify-center"
                                style={{ backgroundColor: secondaryHex }}
                              >
                                {app.notifications}
                              </span>
                            )}
                          </button>
                        ))}
                      </div>
                    </div>
                  </>
                )}
              </div>

              {/* Integrated HILM Keyboard (Command HUD Mode) */}
              <div className={`border-t px-2 pt-1.5 pb-3 ${resolvedKbStyle.bgClass}`}>
                {/* Top-3 Live EXECUTAR Suggestions */}
                <div className="flex items-center gap-1 overflow-x-auto pb-1.5 mb-1 border-b border-white/10">
                  {hudResults.length > 0 ? (
                    hudResults.slice(0, 3).map((res) => (
                      <button
                        key={res.id}
                        type="button"
                        onClick={() => executeHudResult(res)}
                        className="px-2 py-1 rounded text-[10px] font-medium whitespace-nowrap shrink-0 border cursor-pointer"
                        style={{
                          borderColor: `${resolvedKbStyle.accentHex}66`,
                          backgroundColor: `${resolvedKbStyle.accentHex}18`,
                          color: "#F8FAFC",
                        }}
                      >
                        {res.title}
                      </button>
                    ))
                  ) : (
                    <>
                      {["15% de 240", "timer 5m", "zap", "pix"].map((preset) => (
                        <button
                          key={preset}
                          type="button"
                          onClick={() => setQuery(preset)}
                          className="px-2 py-0.5 rounded text-[10px] font-mono whitespace-nowrap shrink-0 bg-white/5 text-slate-300 border border-white/10 hover:text-white cursor-pointer"
                        >
                          {preset}
                        </button>
                      ))}
                    </>
                  )}
                </div>

                {/* Keyboard Rows */}
                <div className="space-y-1">
                  {KEYBOARD_ROWS.map((row, idx) => (
                    <div key={idx} className="flex items-center justify-center gap-1">
                      {row.map((key) => (
                        <button
                          key={key}
                          type="button"
                          onClick={() => setQuery((q) => q + key)}
                          className={`h-7 flex-1 text-[11px] font-medium border flex items-center justify-center active:scale-95 cursor-pointer ${kbRadiusClass} ${resolvedKbStyle.keyClass}`}
                        >
                          {key}
                        </button>
                      ))}
                      {idx === 2 && (
                        <button
                          type="button"
                          onClick={() => setQuery((q) => q.slice(0, -1))}
                          className={`h-7 px-2 text-[10px] font-mono border flex items-center justify-center active:scale-95 cursor-pointer ${kbRadiusClass} ${resolvedKbStyle.keyClass}`}
                        >
                          DEL
                        </button>
                      )}
                    </div>
                  ))}
                  <div className="flex items-center gap-1 pt-0.5">
                    <button
                      type="button"
                      onClick={() => setQuery((q) => `${q} `)}
                      className={`h-7 flex-1 text-[10px] border flex items-center justify-center cursor-pointer ${kbRadiusClass} ${resolvedKbStyle.keyClass}`}
                    >
                      ESPAÇO · PT-BR
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        if (hudResults[0]) executeHudResult(hudResults[0]);
                      }}
                      className={`h-7 px-3 text-[10px] font-mono font-bold text-slate-950 flex items-center justify-center cursor-pointer ${kbRadiusClass}`}
                      style={{ backgroundColor: resolvedKbStyle.accentHex }}
                    >
                      EXECUTAR
                    </button>
                  </div>
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
