import {
  Calculator,
  Check,
  Copy,
  Keyboard,
  Plus,
  Search,
  Tag,
  Terminal,
  X,
  Zap,
} from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import { motion, useReducedMotion } from "motion/react";
import type {
  IconPackId,
  InstalledAppItem,
  KeyboardStyleId,
  LauncherThemeId,
  SlotId,
  TransitionConfig,
} from "../types/launcher";
import { DEFAULT_LAUNCHER_STATE, SLOT_LABELS } from "../data/launcherCatalog";
import {
  isCardlessIconPack,
  usesExpandedGlyphScale,
} from "../data/iconPackRegistry";
import {
  evaluateHilmCommand,
  loadAppAliases,
  loadLearnedTypos,
  loadTimeLaunchScores,
  recordSearchSelection,
  recordTimeLaunch,
  saveAliasesForPackage,
  type HilmCalcResult,
  type HilmCommandActionId,
  type HilmCommandCandidate,
  type HilmKeyboardChipTarget,
} from "../utils/hilmCommandEngine";
import { AppGlyph } from "./AppGlyph";
import { getHilmIconItemMotion } from "./HilmTransitionPreview";

interface AppDrawerModalProps {
  apps: InstalledAppItem[];
  recentPackages?: string[];
  iconPack: IconPackId;
  themeId?: LauncherThemeId;
  keyboardStyle?: KeyboardStyleId;
  targetSlot: SlotId | null;
  focusCommandBar?: boolean;
  transition?: TransitionConfig;
  onClose: () => void;
  onSelectApp: (app: InstalledAppItem, originElement?: HTMLElement | null) => void;
  onPinToSlot?: (app: InstalledAppItem) => void;
  onCommandAction?: (actionId: HilmCommandActionId) => void;
}

const KEYBOARD_BG_CLASS: Record<string, string> = {
  default: "hilm-kb-bg-tactical border-cyan-500/35",
  "luna-entre-luz-e-sombra": "hilm-kb-bg-holo border-[#00E5FF]/40",
  "maya-holographic-presence": "hilm-kb-bg-ceramic border-[#F5B942]/45",
  "iris-solar": "hilm-kb-bg-solar border-amber-500/45",
  "obsidiana-stealth": "hilm-kb-bg-oled border-slate-700/80",
  "hud-tron": "hilm-kb-bg-tron border-emerald-400/50",
  "titanio-liquido": "hilm-kb-bg-titanium border-slate-300/40",
  "terminal-retro": "hilm-kb-bg-terminal border-green-500/50",
  "colmeia-hexagonal": "hilm-kb-bg-hive border-amber-400/50",
  "pixel-8bits": "hilm-kb-bg-pixel border-sky-400/50",
};

export function AppDrawerModal({
  apps,
  recentPackages = [],
  iconPack,
  themeId = "default",
  keyboardStyle = "auto",
  targetSlot,
  focusCommandBar = false,
  transition = DEFAULT_LAUNCHER_STATE.transition,
  onClose,
  onSelectApp,
  onPinToSlot,
  onCommandAction,
}: AppDrawerModalProps) {
  const isLaunchMode = targetSlot === null;
  const [query, setQuery] = useState("");
  const [category, setCategory] = useState<string>("Todos");
  const [userAliases, setUserAliases] = useState<Record<string, string[]>>(() =>
    loadAppAliases()
  );
  const [learnedMatches, setLearnedMatches] = useState<Record<string, string>>(() =>
    loadLearnedTypos()
  );
  const [timeScores, setTimeScores] = useState<Record<string, number>>(() =>
    loadTimeLaunchScores()
  );
  const [editingAliasPkg, setEditingAliasPkg] = useState<string | null>(null);
  const [aliasDraft, setAliasDraft] = useState("");
  const [copiedCalcText, setCopiedCalcText] = useState<string | null>(null);

  const inputRef = useRef<HTMLInputElement>(null);
  const prefersReducedMotion = Boolean(useReducedMotion());
  const isLunaTheme = themeId === "luna-entre-luz-e-sombra";
  const isMayaTheme = themeId === "maya-holographic-presence";
  const isCardless = isCardlessIconPack(iconPack);
  const effectiveKeyboardStyle =
    keyboardStyle === "auto" ? themeId : keyboardStyle;
  const isTerminalStyle = effectiveKeyboardStyle === "terminal-retro";

  useEffect(() => {
    if (isLaunchMode && focusCommandBar) {
      const id = window.setTimeout(() => {
        inputRef.current?.focus();
      }, 60);
      return () => window.clearTimeout(id);
    }
    return undefined;
  }, [isLaunchMode, focusCommandBar]);

  const categories = useMemo(() => {
    const unique = Array.from(new Set(apps.map((a) => a.category)));
    return ["Todos", ...unique];
  }, [apps]);

  const appsInCategory = useMemo(() => {
    if (category === "Todos") return apps;
    return apps.filter((a) => a.category === category);
  }, [apps, category]);

  const evaluation = useMemo(
    () =>
      evaluateHilmCommand({
        rawQuery: query,
        apps: appsInCategory,
        recentPackages,
        userAliases,
        learnedMatches,
        timeScores,
      }),
    [appsInCategory, query, recentPackages, userAliases, learnedMatches, timeScores]
  );

  const filtered = isLaunchMode
    ? evaluation.rankedApps
    : appsInCategory.filter((app) => {
        const q = query.trim().toLowerCase();
        return (
          !q ||
          app.label.toLowerCase().includes(q) ||
          app.packageName.toLowerCase().includes(q)
        );
      });

  const lockedAppPackage =
    isLaunchMode && query.trim() && evaluation.lockedTarget?.kind === "app"
      ? evaluation.lockedTarget.id
      : null;

  const launchAppTracked = (
    app: InstalledAppItem,
    originElement?: HTMLElement | null
  ) => {
    if (isLaunchMode) {
      setTimeScores(recordTimeLaunch(app.packageName));
      if (query.trim()) {
        setLearnedMatches(recordSearchSelection(query, app.packageName));
      }
    }
    onSelectApp(app, originElement);
  };

  const handleCopyCalc = (calc: HilmCalcResult) => {
    try {
      void navigator.clipboard?.writeText(calc.copyValue);
    } catch {
      // Clipboard API may be blocked in non-HTTPS contexts
    }
    setCopiedCalcText(calc.copyValue);
    window.setTimeout(() => setCopiedCalcText(null), 1600);
  };

  const executeCandidate = (
    candidate: HilmCommandCandidate,
    originEl?: HTMLElement | null
  ) => {
    if (candidate.kind === "calc") {
      handleCopyCalc(candidate);
      return;
    }
    if (candidate.kind === "action") {
      onCommandAction?.(candidate.id);
      return;
    }
    launchAppTracked(candidate.app, originEl);
  };

  const handleKeyboardChipClick = (chip: HilmKeyboardChipTarget) => {
    if (chip.kind === "calc" && evaluation.calcResult) {
      handleCopyCalc(evaluation.calcResult);
      return;
    }
    if (chip.kind === "action") {
      onCommandAction?.(chip.id as HilmCommandActionId);
      return;
    }
    const targetApp = apps.find((a) => a.packageName === chip.id);
    if (targetApp) {
      launchAppTracked(targetApp, inputRef.current);
    }
  };

  const handleOpenAliasEditor = (app: InstalledAppItem) => {
    setEditingAliasPkg(app.packageName);
    setAliasDraft((userAliases[app.packageName] ?? []).join(", "));
  };

  const handleSaveAlias = () => {
    if (!editingAliasPkg) return;
    setUserAliases(saveAliasesForPackage(editingAliasPkg, aliasDraft));
    setEditingAliasPkg(null);
    setAliasDraft("");
  };

  const lockedLabel = useMemo(() => {
    const t = evaluation.lockedTarget;
    if (!t || !query.trim()) return null;
    if (t.kind === "calc") return `= ${t.formattedResult}`;
    if (t.kind === "action") return t.title;
    return t.app.label;
  }, [evaluation.lockedTarget, query]);

  const kbStripThemeClass =
    KEYBOARD_BG_CLASS[effectiveKeyboardStyle] ?? KEYBOARD_BG_CLASS.default;

  const commandBarElement = (
    <div
      className={`px-3 py-2 space-y-1.5 border-t ${
        isMayaTheme
          ? "border-[#F5B942]/30 bg-[#0C1018]/95"
          : isLunaTheme
            ? "border-[#00E5FF]/25 bg-[#050811]/95"
            : "border-cyan-500/25 bg-[#060B14]/95"
      }`}
    >
      {/* Interactive Command / Search Input */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          if (isLaunchMode && evaluation.lockedTarget) {
            executeCandidate(evaluation.lockedTarget, inputRef.current);
          } else if (filtered[0]) {
            launchAppTracked(filtered[0], inputRef.current);
          }
        }}
        className={`flex items-center gap-1.5 h-10 px-2.5 rounded-xl border ${
          isTerminalStyle
            ? "bg-[#020802] border-green-500/60 font-mono-tabular"
            : isMayaTheme
              ? "bg-[#151923]/95 border-[#F5B942]/45"
              : isLunaTheme
                ? "bg-[#0A1424]/85 border-[#00E5FF]/40"
                : "bg-[#0C1322] border-cyan-500/40"
        }`}
      >
        {isLaunchMode ? (
          <Terminal
            className={`w-3.5 h-3.5 shrink-0 ${
              isTerminalStyle
                ? "text-green-400"
                : isMayaTheme
                  ? "text-[#F5B942]"
                  : "text-cyan-400"
            }`}
          />
        ) : (
          <Search className="w-3.5 h-3.5 text-slate-400 shrink-0" />
        )}
        <input
          ref={inputRef}
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder={
            isLaunchMode
              ? "app, apelido (zap), 15% de 240 ou comando (wifi, editar)…"
              : "Buscar aplicativo..."
          }
          className={`flex-1 min-w-0 bg-transparent text-xs focus:outline-none ${
            isTerminalStyle
              ? "text-green-300 placeholder:text-green-700 font-mono-tabular"
              : isLunaTheme
                ? "text-[#D9F7FF] placeholder:text-slate-500"
                : "text-slate-100 placeholder:text-slate-500"
          }`}
        />
        {query && (
          <button
            type="button"
            onClick={() => setQuery("")}
            aria-label="Limpar busca"
            className="w-6 h-6 flex items-center justify-center rounded text-slate-400 hover:text-slate-200 cursor-pointer"
          >
            <X className="w-3.5 h-3.5" />
          </button>
        )}
        {isLaunchMode && evaluation.lockedTarget && query.trim() && (
          <button
            type="submit"
            className={`px-2 py-1 rounded-md text-[10px] font-bold tracking-wider uppercase whitespace-nowrap shrink-0 cursor-pointer ${
              isMayaTheme
                ? "bg-[#F5B942] text-slate-950"
                : isLunaTheme
                  ? "bg-[#00E5FF] text-slate-950"
                  : "bg-cyan-400 text-slate-950"
            }`}
          >
            EXECUTAR
          </button>
        )}
      </form>

      {/* Live Launcher ↔ HILM Keyboard Strip Preview */}
      {isLaunchMode && evaluation.topKeyboardTargets.length > 0 && (
        <div
          className={`rounded-xl border px-2 py-1.5 space-y-1 ${kbStripThemeClass}`}
          aria-label="Barra integrada do Teclado HILM"
        >
          <div className="flex items-center justify-between text-[9px] uppercase tracking-wider text-slate-400">
            <span className="flex items-center gap-1">
              <Keyboard className="w-3 h-3 text-cyan-300" />
              <span>Teclado HILM · Alvos em Tempo Real</span>
            </span>
            <span className="font-mono-tabular text-cyan-300/90">
              {evaluation.lockedTarget && query.trim() ? "ENTER = EXECUTAR" : "1-TOQUE"}
            </span>
          </div>
          <div className="grid grid-cols-3 gap-1.5">
            {evaluation.topKeyboardTargets.map((chip, idx) => (
              <button
                key={`${chip.kind}-${chip.id}-${idx}`}
                type="button"
                onClick={() => handleKeyboardChipClick(chip)}
                className={`h-7 px-2 rounded-lg text-[10px] font-semibold truncate border transition-transform active:scale-95 cursor-pointer ${
                  idx === 0 && query.trim()
                    ? isMayaTheme
                      ? "bg-[#F5B942]/25 border-[#F5B942] text-[#FFE49E]"
                      : "bg-cyan-500/25 border-cyan-400 text-cyan-100"
                    : "bg-slate-900/75 border-slate-700/80 text-slate-200 hover:border-cyan-400/50"
                }`}
              >
                {chip.chipLabel}
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );

  return (
    <div
      className={`absolute inset-0 z-30 flex flex-col backdrop-blur-md ${
        isMayaTheme
          ? "bg-[#0E1118]/94 text-[#F8FAFC]"
          : isLunaTheme
            ? "bg-[#05070B]/92 text-[#D9F7FF]"
            : "bg-[#060A12]/96 text-slate-100"
      }`}
      role="dialog"
      aria-modal="true"
      aria-label="HUD de Comando e Aplicativos"
    >
      {/* Top Header */}
      <div
        className={`flex items-center justify-between px-4 pt-8 pb-2.5 border-b ${
          isMayaTheme
            ? "border-[#F5B942]/30"
            : isLunaTheme
              ? "border-[#00E5FF]/25"
              : "border-cyan-500/20"
        }`}
      >
        <div className="min-w-0 flex-1 pr-2">
          <div className="flex items-center gap-2">
            <h3
              className={`font-display text-sm font-semibold tracking-wide truncate ${
                isMayaTheme
                  ? "text-[#F5B942]"
                  : isLunaTheme
                    ? "text-[#00E5FF]"
                    : "text-cyan-300"
              }`}
            >
              {targetSlot
                ? `Selecionar para ${SLOT_LABELS[targetSlot]}`
                : "HILM · Comando & Busca"}
            </h3>
            {lockedLabel && (
              <span
                className={`px-1.5 py-0.5 rounded text-[9px] font-bold uppercase tracking-wider truncate max-w-[125px] ${
                  isMayaTheme
                    ? "bg-[#F5B942]/20 text-[#FFE49E] border border-[#F5B942]/50"
                    : "bg-amber-500/20 text-amber-200 border border-amber-400/50"
                }`}
              >
                ALVO: {lockedLabel}
              </span>
            )}
          </div>
          <p className="text-[10px] text-slate-400 mt-0.5 truncate">
            {targetSlot
              ? "Toque em um aplicativo para vincular ao atalho"
              : `${filtered.length} apps · cálc, apelidos e comandos offline`}
          </p>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Fechar gaveta"
          className="min-w-[40px] min-h-[40px] flex items-center justify-center rounded-lg text-slate-300 hover:text-cyan-300 hover:bg-slate-800/60 transition-colors cursor-pointer"
        >
          <X className="w-5 h-5" />
        </button>
      </div>

      {/* Top search bar preserved ONLY when assigning a shortcut slot */}
      {!isLaunchMode && commandBarElement}

      {/* Categories Filter */}
      <div
        className={`px-3 py-2 border-b ${
          isMayaTheme
            ? "border-[#232936]"
            : isLunaTheme
              ? "border-[#0A1424]"
              : "border-slate-800/80"
        }`}
      >
        <div className="flex items-center gap-1.5 overflow-x-auto pb-0.5 hud-scroll">
          {categories.map((cat) => (
            <button
              key={cat}
              type="button"
              onClick={() => setCategory(cat)}
              className={`px-2.5 py-1 text-[10px] font-medium rounded-md whitespace-nowrap shrink-0 transition-colors cursor-pointer ${
                category === cat
                  ? isMayaTheme
                    ? "bg-[#F5B942]/18 text-[#FFE49E] border border-[#F5B942]/60"
                    : isLunaTheme
                      ? "bg-[#00E5FF]/15 text-[#D9F7FF] border border-[#00E5FF]/55"
                      : "bg-cyan-500/20 text-cyan-300 border border-cyan-400/50"
                  : isMayaTheme
                    ? "bg-[#151923]/80 text-slate-300 border border-[#2563EB]/25 hover:text-[#FFE49E]"
                    : isLunaTheme
                      ? "bg-[#0A1424]/75 text-slate-300 border border-[#398BFF]/20 hover:text-[#D9F7FF]"
                      : "bg-slate-900/80 text-slate-400 border border-slate-800 hover:text-slate-200"
              }`}
            >
              {cat}
            </button>
          ))}
        </div>
      </div>

      {/* Inline Alias Editor Popover */}
      {editingAliasPkg && (
        <div className="mx-3 mt-2 p-2.5 rounded-xl bg-[#0B1322] border border-cyan-400/60 space-y-2">
          <div className="flex items-center justify-between text-[11px] font-semibold text-cyan-200">
            <span>
              Apelidos HUD ·{" "}
              {apps.find((a) => a.packageName === editingAliasPkg)?.label}
            </span>
            <button
              type="button"
              onClick={() => setEditingAliasPkg(null)}
              className="text-slate-400 hover:text-slate-200 cursor-pointer"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
          <div className="flex items-center gap-1.5">
            <input
              type="text"
              value={aliasDraft}
              onChange={(e) => setAliasDraft(e.target.value)}
              placeholder="Ex.: banco, pix, zap"
              className="flex-1 h-8 px-2 rounded-lg bg-[#060B14] border border-slate-700 text-[11px] text-slate-100 focus:outline-none focus:border-cyan-400"
            />
            <button
              type="button"
              onClick={handleSaveAlias}
              className="h-8 px-2.5 rounded-lg bg-cyan-500 text-slate-950 text-[11px] font-bold flex items-center gap-1 cursor-pointer"
            >
              <Check className="w-3 h-3" />
              <span>Salvar</span>
            </button>
          </div>
        </div>
      )}

      {/* App Grid */}
      <div className="flex-1 overflow-y-auto p-3 hud-scroll">
        {filtered.length === 0 &&
        !evaluation.calcResult &&
        evaluation.quickActions.length === 0 ? (
          <div className="h-40 flex flex-col items-center justify-center text-center px-4 text-xs text-slate-400 space-y-1">
            <span>Nenhum alvo encontrado para &quot;{query}&quot;.</span>
            <span className="text-[10px] text-slate-500">
              Experimente 15% de 240, wifi, tema, editar ou um apelido como zap.
            </span>
          </div>
        ) : (
          <div className="grid grid-cols-4 gap-2 perspective-[620px]">
            {filtered.map((app, index) => {
              const itemMotion = getHilmIconItemMotion(
                transition,
                index,
                prefersReducedMotion
              );
              const isLockedApp = app.packageName === lockedAppPackage;
              const aliases = userAliases[app.packageName];
              return (
                <motion.div
                  key={`${category}-${transition.effect}-${app.packageName}`}
                  initial={itemMotion.initial}
                  animate={itemMotion.animate}
                  transition={itemMotion.transition}
                  className={`group relative flex flex-col items-center p-2 rounded-xl transition-colors ${
                    isLockedApp
                      ? isMayaTheme
                        ? "bg-[#F5B942]/14 border border-[#F5B942]"
                        : isLunaTheme
                          ? "bg-[#00E5FF]/14 border border-[#00E5FF]"
                          : "bg-cyan-500/15 border border-cyan-400"
                      : isMayaTheme
                        ? "bg-transparent border border-transparent hover:border-[#F5B942]/35"
                        : isLunaTheme
                          ? "bg-transparent border border-transparent hover:border-[#00E5FF]/35"
                          : "bg-[#0B121E]/70 border border-slate-800/70 hover:border-cyan-400/50"
                  }`}
                >
                  <button
                    type="button"
                    onClick={(e) => {
                      const iconEl =
                        e.currentTarget.querySelector<HTMLElement>(
                          "[data-portal-glyph]"
                        );
                      launchAppTracked(app, iconEl ?? e.currentTarget);
                    }}
                    className="w-full flex flex-col items-center gap-1.5 min-h-[44px] active:scale-95 transition-transform focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan-400 rounded-lg cursor-pointer"
                  >
                    <div
                      data-portal-glyph="true"
                      className={
                        isCardless
                          ? "w-11 h-11 flex items-center justify-center"
                          : "w-10 h-10 rounded-full bg-[#060A12] border border-cyan-500/30 flex items-center justify-center"
                      }
                    >
                      <AppGlyph
                        app={app}
                        iconPack={iconPack}
                        sizeClass={
                          isCardless
                            ? "w-10 h-10"
                            : usesExpandedGlyphScale(iconPack)
                              ? "w-7 h-7"
                              : "w-5 h-5"
                        }
                      />
                    </div>
                    <span
                      className={`text-[10.5px] truncate w-full text-center ${
                        isLockedApp
                          ? isMayaTheme
                            ? "text-[#FFE49E] font-semibold"
                            : "text-cyan-200 font-semibold"
                          : isLunaTheme
                            ? "text-[#D9F7FF]"
                            : "text-slate-200"
                      }`}
                    >
                      {app.label}
                    </span>
                  </button>
                  {aliases && aliases.length > 0 && (
                    <span className="text-[9px] text-cyan-300/80 truncate max-w-full">
                      #{aliases[0]}
                    </span>
                  )}
                  {isLaunchMode && (
                    <div className="mt-1 flex items-center gap-1.5">
                      {onPinToSlot && (
                        <button
                          type="button"
                          onClick={() => onPinToSlot(app)}
                          title="Fixar na tela inicial"
                          aria-label={`Fixar ${app.label} na tela inicial`}
                          className={`px-1 py-0.5 text-[9px] flex items-center gap-0.5 cursor-pointer ${
                            isLunaTheme
                              ? "text-[#FFB45C]/90 hover:text-[#FFB45C]"
                              : "text-amber-300/90 hover:text-amber-200"
                          }`}
                        >
                          <Plus className="w-2.5 h-2.5" />
                          <span>Fixar</span>
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={() => handleOpenAliasEditor(app)}
                        title="Definir apelido HUD"
                        aria-label={`Definir apelido para ${app.label}`}
                        className="p-0.5 text-slate-400 hover:text-cyan-300 cursor-pointer"
                      >
                        <Tag className="w-2.5 h-2.5" />
                      </button>
                    </div>
                  )}
                </motion.div>
              );
            })}
          </div>
        )}
      </div>

      {/* Thumb-Anchored Command Capsules (Calc + System/Launcher Actions + #1 Target) */}
      {isLaunchMode &&
        query.trim() &&
        (evaluation.calcResult ||
          evaluation.quickActions.length > 0 ||
          evaluation.lockedTarget?.kind === "app") && (
          <div className="px-3 pt-2 pb-1 space-y-1.5 border-t border-slate-800/70 bg-[#050810]/90">
            {evaluation.calcResult && (
              <button
                type="button"
                onClick={() => handleCopyCalc(evaluation.calcResult!)}
                className="w-full px-2.5 py-2 rounded-xl bg-[#0D1626] border border-amber-400/60 hover:border-amber-300 flex items-center justify-between gap-2 text-left cursor-pointer"
              >
                <div className="flex items-center gap-2 min-w-0">
                  <span className="px-1.5 py-0.5 rounded bg-amber-500/20 border border-amber-400/40 text-[9px] font-bold text-amber-200 flex items-center gap-1 shrink-0">
                    <Calculator className="w-2.5 h-2.5" />
                    CALC
                  </span>
                  <div className="min-w-0">
                    <div className="text-xs font-bold font-mono-tabular text-slate-100 truncate">
                      = {evaluation.calcResult.formattedResult}
                    </div>
                    <div className="text-[10px] text-slate-400 truncate">
                      {evaluation.calcResult.expression}
                    </div>
                  </div>
                </div>
                <span className="text-[10px] font-bold text-cyan-300 flex items-center gap-1 shrink-0">
                  {copiedCalcText === evaluation.calcResult.copyValue ? (
                    <>
                      <Check className="w-3 h-3 text-emerald-400" />
                      <span className="text-emerald-300">COPIADO</span>
                    </>
                  ) : (
                    <>
                      <Copy className="w-3 h-3" />
                      <span>COPIAR</span>
                    </>
                  )}
                </span>
              </button>
            )}

            {evaluation.quickActions.map((action) => (
              <button
                key={action.id}
                type="button"
                onClick={() => onCommandAction?.(action.id)}
                className={`w-full px-2.5 py-1.5 rounded-xl border flex items-center justify-between gap-2 text-left cursor-pointer ${
                  evaluation.lockedTarget?.id === action.id
                    ? "bg-cyan-500/18 border-cyan-400"
                    : "bg-[#0B121F] border-slate-700/80 hover:border-cyan-400/60"
                }`}
              >
                <div className="flex items-center gap-2 min-w-0">
                  <span className="px-1.5 py-0.5 rounded bg-cyan-500/15 border border-cyan-400/40 text-[9px] font-bold text-cyan-200 flex items-center gap-1 shrink-0">
                    <Zap className="w-2.5 h-2.5" />
                    {action.badge}
                  </span>
                  <div className="min-w-0">
                    <div className="text-xs font-semibold text-slate-100 truncate">
                      {action.title}
                    </div>
                    <div className="text-[10px] text-slate-400 truncate">
                      {action.subtitle}
                    </div>
                  </div>
                </div>
                <span className="text-[10px] font-bold text-cyan-300 shrink-0">
                  ABRIR
                </span>
              </button>
            ))}

            {evaluation.lockedTarget?.kind === "app" && (
              <button
                type="button"
                onClick={(e) =>
                  launchAppTracked(
                    evaluation.lockedTarget!.kind === "app"
                      ? evaluation.lockedTarget!.app
                      : apps[0],
                    e.currentTarget
                  )
                }
                className={`w-full px-2.5 py-1.5 rounded-xl border flex items-center justify-between gap-2 text-left cursor-pointer ${
                  isMayaTheme
                    ? "bg-[#F5B942]/18 border-[#F5B942]"
                    : "bg-cyan-500/16 border-cyan-400"
                }`}
              >
                <div className="flex items-center gap-2 min-w-0">
                  <span className="px-1.5 py-0.5 rounded bg-cyan-400/20 border border-cyan-400/50 text-[9px] font-bold text-cyan-100 shrink-0">
                    ALVO #1
                  </span>
                  <div className="min-w-0">
                    <div className="text-xs font-bold text-slate-100 truncate">
                      {evaluation.lockedTarget.app.label}
                    </div>
                    {evaluation.lockedTarget.matchedHint && (
                      <div className="text-[10px] text-cyan-300/80 truncate">
                        Correspondência: {evaluation.lockedTarget.matchedHint}
                      </div>
                    )}
                  </div>
                </div>
                <span className="text-[10px] font-bold text-cyan-200 shrink-0">
                  ABRIR
                </span>
              </button>
            )}
          </div>
        )}

      {/* Thumb-Zone Command Bar in Launch Mode */}
      {isLaunchMode && commandBarElement}
    </div>
  );
}
