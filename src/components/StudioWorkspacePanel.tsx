import { useEffect, useState, type ReactNode } from "react";
import {
  CheckCircle2,
  ChevronDown,
  Clock,
  Download,
  FileCode2,
  FolderOpen,
  Hand,
  ImagePlus,
  Keyboard,
  Layers,
  LayoutGrid,
  Moon,
  Palette,
  Pencil,
  Plus,
  RotateCcw,
  ShieldCheck,
  Sliders,
  Sparkles,
  Trash2,
  Upload,
  Zap,
} from "lucide-react";
import type {
  AndroidProjectTreeResponse,
  HilmKeyboardSnippet,
  HudAccentConfig,
  IconPackId,
  KeyboardKeyShapeId,
  KeyboardStyleId,
  LauncherGestureAction,
  LauncherGesturesConfig,
  LauncherPersistedState,
  LauncherThemeId,
  TransitionConfig,
  WallpaperId,
} from "../types/launcher";
import {
  ACCEPTANCE_CRITERIA,
  DEFAULT_GESTURES_CONFIG,
  DEFAULT_HUD_ACCENT_CONFIG,
  DEFAULT_KEYBOARD_SNIPPETS,
  GESTURE_ACTION_OPTIONS,
  GESTURE_TRIGGER_LABELS,
  HUD_ACCENT_PALETTES,
  INSTALLED_APPS_CATALOG,
  KEYBOARD_KEY_SHAPES,
  KEYBOARD_STYLES,
  LAUNCHER_THEMES,
  SLOT_IDS,
  SLOT_LABELS,
  TRANSITION_EFFECTS,
  WALLPAPERS,
} from "../data/launcherCatalog";
import { IconPackManagerPanel } from "./IconPackManagerPanel";
import { HilmTransitionPreview } from "./HilmTransitionPreview";
import { HilmKeyboardPreview } from "./HilmKeyboardPreview";

export type WorkspaceTab = "personalizacao" | "androidide" | "criterios";

type SettingsFolderKey =
  | "teclado"
  | "aparencia"
  | "adaptacao"
  | "snippets"
  | "icones"
  | "privacidade";

function SettingsFolderAccordion({
  title,
  summary,
  icon,
  expanded,
  onToggle,
  children,
}: {
  title: string;
  summary: string;
  icon: ReactNode;
  expanded: boolean;
  onToggle: () => void;
  children: ReactNode;
}) {
  return (
    <section
      className={`rounded-2xl border transition-colors ${
        expanded
          ? "bg-[#0A111D] border-cyan-400/40"
          : "bg-[#090F1A] border-slate-800 hover:border-cyan-500/30"
      }`}
    >
      <button
        type="button"
        onClick={onToggle}
        aria-expanded={expanded}
        className="w-full px-4 py-3.5 flex items-center gap-3 text-left cursor-pointer"
      >
        <div className="w-9 h-9 rounded-xl bg-[#111E33] border border-cyan-400/35 flex items-center justify-center shrink-0">
          {icon}
        </div>
        <div className="min-w-0 flex-1">
          <div className="font-display text-sm font-semibold text-slate-100">
            {title}
          </div>
          <div
            className={`text-[11px] truncate mt-0.5 ${
              expanded ? "text-cyan-300" : "text-slate-400"
            }`}
          >
            {summary}
          </div>
        </div>
        <ChevronDown
          className={`w-4 h-4 text-cyan-300 shrink-0 transition-transform duration-200 ${
            expanded ? "rotate-180" : "rotate-0"
          }`}
        />
      </button>

      {expanded && (
        <div className="px-4 pb-4 pt-3 border-t border-cyan-500/15 space-y-5">
          {children}
        </div>
      )}
    </section>
  );
}

interface StudioWorkspacePanelProps {
  activeTab: WorkspaceTab;
  onChangeTab: (tab: WorkspaceTab) => void;
  state: LauncherPersistedState;
  isEditMode: boolean;
  onToggleEditMode: (active: boolean) => void;
  onSelectTheme: (themeId: LauncherThemeId) => void;
  onSelectKeyboardStyle: (styleId: KeyboardStyleId) => void;
  onSelectKeyboardKeyShape: (shapeId: KeyboardKeyShapeId) => void;
  onToggleKeyboardAutocorrect: (enabled: boolean) => void;
  onToggleKeyboardPressEffect: (enabled: boolean) => void;
  onUpdateKeyboardSnippets: (snippets: HilmKeyboardSnippet[]) => void;
  onUpdateKeyboardAdaptive: (patch: {
    keyboardNightAdaptive?: boolean;
    keyboardNightStyle?: Exclude<KeyboardStyleId, "auto">;
    keyboardAppRules?: Record<string, Exclude<KeyboardStyleId, "auto">>;
  }) => void;
  onUpdateGestures: (gestures: LauncherGesturesConfig) => void;
  onUpdateHudAccent: (hudAccent: HudAccentConfig) => void;
  onSelectIconPack: (pack: IconPackId) => void;
  onSelectWallpaper: (wallpaperId: WallpaperId, customUrl?: string) => void;
  onChangeOpacity: (opacity: number) => void;
  onUpdateTransition: (transition: TransitionConfig) => void;
  onImportState: (imported: Partial<LauncherPersistedState>) => void;
  onResetState: () => void;
}

export function StudioWorkspacePanel({
  activeTab,
  onChangeTab,
  state,
  isEditMode,
  onToggleEditMode,
  onSelectTheme,
  onSelectKeyboardStyle,
  onSelectKeyboardKeyShape,
  onToggleKeyboardAutocorrect,
  onToggleKeyboardPressEffect,
  onUpdateKeyboardSnippets,
  onUpdateKeyboardAdaptive,
  onUpdateGestures,
  onUpdateHudAccent,
  onSelectIconPack,
  onSelectWallpaper,
  onChangeOpacity,
  onUpdateTransition,
  onImportState,
  onResetState,
}: StudioWorkspacePanelProps) {
  const [layoutTransferStatus, setLayoutTransferStatus] = useState<string | null>(null);
  const [privacyActionStatus, setPrivacyActionStatus] = useState<string | null>(null);
  const [openFolders, setOpenFolders] = useState<Record<SettingsFolderKey, boolean>>({
    teclado: true,
    aparencia: false,
    adaptacao: false,
    snippets: false,
    icones: false,
    privacidade: false,
  });
  const [draftTransition, setDraftTransition] = useState<TransitionConfig>(state.transition);
  const [previewReplaySeq, setPreviewReplaySeq] = useState(0);
  const [transitionAppliedNotice, setTransitionAppliedNotice] = useState(false);
  const [newSnippetTrigger, setNewSnippetTrigger] = useState("");
  const [newSnippetText, setNewSnippetText] = useState("");
  const [newRulePackage, setNewRulePackage] = useState(
    INSTALLED_APPS_CATALOG[0]?.packageName || "com.whatsapp"
  );
  const [newRuleStyle, setNewRuleStyle] =
    useState<Exclude<KeyboardStyleId, "auto">>("terminal-retro");
  const [treeData, setTreeData] = useState<AndroidProjectTreeResponse | null>(null);
  const [treeError, setTreeError] = useState<string | null>(null);
  const [selectedFilePath, setSelectedFilePath] = useState<string>(
    "app/src/main/java/com/nossouniverso/launcher/ui/home/HomeActivity.kt"
  );
  const [fileContent, setFileContent] = useState<string>("");
  const [loadingFile, setLoadingFile] = useState(false);

  const toggleFolder = (key: SettingsFolderKey) => {
    setOpenFolders((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  const activeSnippets = state.keyboardSnippets ?? DEFAULT_KEYBOARD_SNIPPETS;
  const activeNightAdaptive = state.keyboardNightAdaptive ?? false;
  const activeNightStyle = state.keyboardNightStyle ?? "obsidiana-stealth";
  const activeAppRules = state.keyboardAppRules ?? {};
  const activeGestures = state.gestures ?? DEFAULT_GESTURES_CONFIG;
  const activeHudAccent = state.hudAccent ?? DEFAULT_HUD_ACCENT_CONFIG;
  const nonAutoKeyboardStyles = KEYBOARD_STYLES.filter(
    (s): s is { id: Exclude<KeyboardStyleId, "auto">; name: string; badge: string; description: string } =>
      s.id !== "auto"
  );
  const activeKeyboardStyleName =
    KEYBOARD_STYLES.find((s) => s.id === (state.keyboardStyle || "auto"))?.name ||
    "Automático";

  useEffect(() => {
    setDraftTransition(state.transition);
  }, [state.transition.enabled, state.transition.effect, state.transition.durationMs]);

  useEffect(() => {
    let active = true;
    fetch("/api/android-project/tree")
      .then((res) => {
        if (!res.ok) throw new Error("Falha ao carregar árvore do projeto Android.");
        return res.json();
      })
      .then((data: AndroidProjectTreeResponse) => {
        if (active) setTreeData(data);
      })
      .catch((err: Error) => {
        if (active) setTreeError(err.message);
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (activeTab !== "androidide" || !selectedFilePath) return;
    let active = true;
    setLoadingFile(true);
    fetch(`/api/android-project/file?path=${encodeURIComponent(selectedFilePath)}`)
      .then((res) => res.json())
      .then((data) => {
        if (!active) return;
        if (data.isBinary) {
          setFileContent(
            `Arquivo binário (${data.path}) · ${(data.size / 1024).toFixed(1)} KB`
          );
        } else {
          setFileContent(data.content || "");
        }
      })
      .catch(() => {
        if (active) setFileContent("Não foi possível carregar o conteúdo do arquivo.");
      })
      .finally(() => {
        if (active) setLoadingFile(false);
      });

    return () => {
      active = false;
    };
  }, [activeTab, selectedFilePath]);

  const handleWallpaperUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === "string") {
        onSelectWallpaper("custom", reader.result);
      }
    };
    reader.readAsDataURL(file);
  };

  const handleExportLayoutJson = () => {
    const payload = {
      schema: "nosso_universo_layout_v1",
      exportedAt: new Date().toISOString(),
      themeId: state.themeId || "default",
      keyboardStyle: state.keyboardStyle || "auto",
      keyboardKeyShape: state.keyboardKeyShape || "auto",
      keyboardAutocorrect: state.keyboardAutocorrect ?? true,
      keyboardPressEffect: state.keyboardPressEffect ?? true,
      keyboardSnippets: activeSnippets,
      keyboardNightAdaptive: activeNightAdaptive,
      keyboardNightStyle: activeNightStyle,
      keyboardAppRules: activeAppRules,
      gestures: activeGestures,
      hudAccent: activeHudAccent,
      iconPack: state.iconPack,
      wallpaperId: state.wallpaperId,
      panelOpacity: state.panelOpacity,
      transition: state.transition,
      slots: state.slots,
    };
    const blob = new Blob([JSON.stringify(payload, null, 2)], {
      type: "application/json",
    });
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = "nosso-universo-backup.json";
    document.body.appendChild(anchor);
    anchor.click();
    document.body.removeChild(anchor);
    window.setTimeout(() => URL.revokeObjectURL(url), 1500);
    setLayoutTransferStatus("Backup .json exportado com sucesso.");
  };

  const handleImportLayoutJson = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      try {
        const parsed = JSON.parse(String(reader.result || "")) as Partial<LauncherPersistedState>;
        if (!parsed || typeof parsed !== "object" || !parsed.slots) {
          setLayoutTransferStatus("Arquivo JSON inválido para backup do launcher.");
          return;
        }
        onImportState(parsed);
        setLayoutTransferStatus("Layout restaurado a partir do arquivo .json.");
      } catch {
        setLayoutTransferStatus("Não foi possível ler o arquivo .json selecionado.");
      }
    };
    reader.readAsText(file);
  };

  return (
    <div className="flex flex-col h-full bg-[#080D15] border border-slate-800/90 rounded-2xl overflow-hidden">
      {/* Sub-tabs Bar */}
      <div className="flex items-center justify-between gap-4 px-5 py-3.5 border-b border-slate-800 bg-[#0A101A]">
        <div className="flex items-center gap-1.5 p-1 rounded-lg bg-[#06090F] border border-slate-800 overflow-x-auto">
          <button
            type="button"
            onClick={() => onChangeTab("personalizacao")}
            className={`px-3 py-1.5 rounded-md text-xs font-medium whitespace-nowrap shrink-0 flex items-center gap-1.5 transition-colors cursor-pointer ${
              activeTab === "personalizacao"
                ? "bg-cyan-500/15 text-cyan-300 border border-cyan-400/40"
                : "text-slate-400 hover:text-slate-200"
            }`}
          >
            <Sliders className="w-3.5 h-3.5" />
            <span>Personalização</span>
          </button>
          <button
            type="button"
            onClick={() => onChangeTab("androidide")}
            className={`px-3 py-1.5 rounded-md text-xs font-medium whitespace-nowrap shrink-0 flex items-center gap-1.5 transition-colors cursor-pointer ${
              activeTab === "androidide"
                ? "bg-cyan-500/15 text-cyan-300 border border-cyan-400/40"
                : "text-slate-400 hover:text-slate-200"
            }`}
          >
            <FileCode2 className="w-3.5 h-3.5" />
            <span>Projeto AndroidIDE</span>
          </button>
          <button
            type="button"
            onClick={() => onChangeTab("criterios")}
            className={`px-3 py-1.5 rounded-md text-xs font-medium whitespace-nowrap shrink-0 flex items-center gap-1.5 transition-colors cursor-pointer ${
              activeTab === "criterios"
                ? "bg-cyan-500/15 text-cyan-300 border border-cyan-400/40"
                : "text-slate-400 hover:text-slate-200"
            }`}
          >
            <Layers className="w-3.5 h-3.5" />
            <span>Critérios & Arquitetura</span>
          </button>
        </div>

        <button
          type="button"
          onClick={() => onToggleEditMode(!isEditMode)}
          className={`px-3 py-1.5 rounded-lg text-xs font-medium whitespace-nowrap shrink-0 flex items-center gap-1.5 border transition-colors cursor-pointer ${
            isEditMode
              ? "bg-amber-500/15 border-amber-400/60 text-amber-200"
              : "bg-slate-900 border-slate-700 text-slate-200 hover:border-cyan-400/50"
          }`}
        >
          <Pencil className="w-3.5 h-3.5" />
          <span>{isEditMode ? "Sair da Edição" : "Editar Atalhos"}</span>
        </button>
      </div>

      {/* Tab Content */}
      <div className="flex-1 overflow-y-auto p-6 space-y-8 hud-scroll">
        {activeTab === "personalizacao" && (
          <div className="space-y-3">
            {/* 1. Teclado */}
            <SettingsFolderAccordion
              title="Teclado"
              summary={`${(state.keyboardAutocorrect ?? true) ? "Autocorreção ativa" : "Sem autocorreção"} · ${(state.keyboardPressEffect ?? true) ? "Efeito 3D ativo" : "Sem efeito 3D"} · Prévia interativa`}
              icon={<Keyboard className="w-4 h-4 text-cyan-300" />}
              expanded={openFolders.teclado}
              onToggle={() => toggleFolder("teclado")}
            >
              <div className="flex flex-wrap items-center justify-between gap-3">
                <p className="text-xs text-slate-400">
                  Comportamento do Teclado HILM nativo do sistema (autocorreção, resposta ao toque e área de teste ao vivo).
                </p>

                <div className="flex flex-wrap items-center gap-2">
                  <label className="flex items-center gap-2 px-3 py-1.5 rounded-lg bg-[#0D1523] border border-slate-700 text-xs font-medium text-slate-200 cursor-pointer select-none">
                    <input
                      type="checkbox"
                      checked={state.keyboardAutocorrect ?? true}
                      onChange={(e) => onToggleKeyboardAutocorrect(e.target.checked)}
                      className="accent-cyan-400 cursor-pointer"
                    />
                    <span>Autocorreção no Espaço</span>
                  </label>
                  <label className="flex items-center gap-2 px-3 py-1.5 rounded-lg bg-[#0D1523] border border-slate-700 text-xs font-medium text-slate-200 cursor-pointer select-none">
                    <input
                      type="checkbox"
                      checked={state.keyboardPressEffect ?? true}
                      onChange={(e) => onToggleKeyboardPressEffect(e.target.checked)}
                      className="accent-cyan-400 cursor-pointer"
                    />
                    <span>Efeito dinâmico 3D ao tocar</span>
                  </label>
                </div>
              </div>

              <HilmKeyboardPreview
                keyboardStyle={state.keyboardStyle || "auto"}
                keyboardKeyShape={state.keyboardKeyShape || "auto"}
                activeThemeId={state.themeId || "default"}
                autocorrectEnabled={state.keyboardAutocorrect ?? true}
                pressEffectEnabled={state.keyboardPressEffect ?? true}
                snippets={activeSnippets}
                nightAdaptive={activeNightAdaptive}
                nightStyle={activeNightStyle}
                appRules={activeAppRules}
              />
            </SettingsFolderAccordion>

            {/* 2. Aparência */}
            <SettingsFolderAccordion
              title="Aparência"
              summary={`${activeKeyboardStyleName} · Opacidade ${state.panelOpacity}% · ${state.transition.enabled ? "Transições ativas" : "Transições desligadas"}`}
              icon={<Palette className="w-4 h-4 text-amber-300" />}
              expanded={openFolders.aparencia}
              onToggle={() => toggleFolder("aparencia")}
            >
              {/* Exclusive Launcher Theme Switcher */}
              <div className="space-y-3 pb-5 border-b border-slate-800/80">
                <div>
                  <h3 className="font-display text-sm font-semibold text-slate-100 flex items-center gap-2">
                    <Sparkles className="w-4 h-4 text-[#00E5FF]" />
                    <span>Tema Exclusivo do Launcher</span>
                  </h3>
                  <p className="text-xs text-slate-400 mt-0.5">
                    Alterne instantaneamente entre a HUD padrão, o Tema Luna — Entre Luz e Sombra e o Tema Maya — Holographic Presence.
                  </p>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  {LAUNCHER_THEMES.map((theme) => {
                    const activeTheme = state.themeId || "default";
                    const selected = activeTheme === theme.id;
                    const isLunaCard = theme.id === "luna-entre-luz-e-sombra";
                    const isMayaCard = theme.id === "maya-holographic-presence";
                    return (
                      <button
                        key={theme.id}
                        type="button"
                        onClick={() => onSelectTheme(theme.id)}
                        className={`p-3.5 rounded-xl text-left border transition-colors cursor-pointer ${
                          selected
                            ? isMayaCard
                              ? "bg-[#F5B942]/10 border-[#F5B942]/75 shadow-[0_0_20px_rgba(245,185,66,0.14)]"
                              : isLunaCard
                                ? "bg-[#00E5FF]/10 border-[#00E5FF]/70 shadow-[0_0_20px_rgba(0,229,255,0.12)]"
                                : "bg-cyan-500/10 border-cyan-400/60"
                            : "bg-[#0B111C] border-slate-800 hover:border-slate-700"
                        }`}
                      >
                        <div className="flex items-center justify-between gap-2">
                          <span className="text-xs font-semibold text-slate-100">
                            {theme.name}
                          </span>
                          <span
                            className={`text-[10px] font-mono-tabular shrink-0 ${
                              selected
                                ? isMayaCard
                                  ? "text-[#F5B942]"
                                  : "text-[#00E5FF]"
                                : "text-slate-400"
                            }`}
                          >
                            {selected ? "Ativo" : theme.badge}
                          </span>
                        </div>
                        <p className="text-xs text-slate-400 mt-1 leading-snug">
                          {theme.subtitle}
                        </p>
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Keyboard Visual Styles & Key Shapes */}
              <div className="space-y-4 pb-5 border-b border-slate-800/80">
                <div>
                  <h3 className="font-display text-sm font-semibold text-slate-100">
                    Estilos Visuais e Formato das Teclas
                  </h3>
                  <p className="text-xs text-slate-400 mt-0.5">
                    Combine qualquer identidade visual do Teclado HILM com o formato geométrico desejado.
                  </p>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5">
                  {KEYBOARD_STYLES.map((item) => {
                    const activeStyle = state.keyboardStyle || "auto";
                    const selected = activeStyle === item.id;
                    const selectedStyleClass =
                      item.id === "maya-holographic-presence"
                        ? "bg-[#F5B942]/10 border-[#F5B942]/75 shadow-[0_0_18px_rgba(245,185,66,0.12)]"
                        : item.id === "iris-solar"
                          ? "bg-[#FB923C]/10 border-[#FB923C]/75 shadow-[0_0_18px_rgba(251,146,60,0.12)]"
                          : item.id === "colmeia-hexagonal"
                            ? "bg-amber-500/12 border-amber-400/80 shadow-[0_0_18px_rgba(245,158,11,0.16)]"
                            : item.id === "pixel-8bits"
                              ? "bg-fuchsia-500/10 border-cyan-400/80 shadow-[0_0_18px_rgba(244,63,94,0.15)]"
                              : item.id === "hud-tron"
                                ? "bg-emerald-500/10 border-emerald-400/75 shadow-[0_0_18px_rgba(16,185,129,0.12)]"
                                : item.id === "terminal-retro"
                                  ? "bg-green-500/10 border-green-400/75 shadow-[0_0_18px_rgba(34,197,94,0.12)]"
                                  : item.id === "titanio-liquido"
                                    ? "bg-slate-400/10 border-slate-300/75"
                                    : item.id === "obsidiana-stealth"
                                      ? "bg-black border-slate-500/80"
                                      : "bg-cyan-500/10 border-cyan-400/65";
                    const selectedBadgeColor =
                      item.id === "maya-holographic-presence"
                        ? "text-[#F5B942]"
                        : item.id === "iris-solar"
                          ? "text-[#FB923C]"
                          : item.id === "colmeia-hexagonal"
                            ? "text-amber-300"
                            : item.id === "pixel-8bits"
                              ? "text-yellow-300"
                              : item.id === "hud-tron"
                                ? "text-emerald-300"
                                : item.id === "terminal-retro"
                                  ? "text-green-400"
                                  : item.id === "titanio-liquido"
                                    ? "text-slate-200"
                                    : "text-[#00E5FF]";
                    return (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => onSelectKeyboardStyle(item.id)}
                        className={`p-3 rounded-xl text-left border transition-colors cursor-pointer ${
                          selected
                            ? selectedStyleClass
                            : "bg-[#0B111C] border-slate-800 hover:border-slate-700"
                        }`}
                      >
                        <div className="flex items-center justify-between gap-2">
                          <span className="text-xs font-semibold text-slate-100">
                            {item.name}
                          </span>
                          <span
                            className={`text-[10px] font-mono-tabular shrink-0 ${
                              selected ? selectedBadgeColor : "text-slate-400"
                            }`}
                          >
                            {selected ? "Ativo" : item.badge}
                          </span>
                        </div>
                        <p className="text-[11px] text-slate-400 mt-1 leading-snug">
                          {item.description}
                        </p>
                      </button>
                    );
                  })}
                </div>

                <div className="space-y-2.5 pt-1">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-semibold text-amber-300">
                      Formato das Teclas
                    </span>
                    <span className="text-[11px] text-slate-400">
                      Combine qualquer tema com o formato desejado
                    </span>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2">
                    {KEYBOARD_KEY_SHAPES.map((shape) => {
                      const activeShape = state.keyboardKeyShape || "auto";
                      const selected = activeShape === shape.id;
                      return (
                        <button
                          key={shape.id}
                          type="button"
                          onClick={() => onSelectKeyboardKeyShape(shape.id)}
                          className={`p-2.5 rounded-xl text-left border transition-colors cursor-pointer ${
                            selected
                              ? "bg-cyan-500/10 border-cyan-400/65"
                              : "bg-[#0B111C] border-slate-800 hover:border-slate-700"
                          }`}
                        >
                          <div className="flex items-center justify-between gap-2">
                            <span className="text-xs font-semibold text-slate-100">
                              {shape.name}
                            </span>
                            {selected && (
                              <span className="text-[10px] font-mono-tabular text-cyan-300 shrink-0">
                                Ativo
                              </span>
                            )}
                          </div>
                          <p className="text-[11px] text-slate-400 mt-0.5 leading-snug">
                            {shape.description}
                          </p>
                        </button>
                      );
                    })}
                  </div>
                </div>
              </div>

              {/* Wallpaper & HUD Transparency */}
              <div className="space-y-4 pb-5 border-b border-slate-800/80">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h3 className="font-display text-sm font-semibold text-slate-100">
                      Papel de Parede e Transparência HUD
                    </h3>
                    <p className="text-xs text-slate-400 mt-0.5">
                      Os painéis HUD mantêm transparência para exibir o papel de parede ao fundo.
                    </p>
                  </div>
                  <label className="px-3 py-2 rounded-lg bg-[#0D1523] border border-slate-700 hover:border-cyan-400/50 text-xs font-medium text-slate-200 flex items-center gap-1.5 cursor-pointer whitespace-nowrap shrink-0">
                    <ImagePlus className="w-3.5 h-3.5 text-cyan-300" />
                    <span>Imagem Própria</span>
                    <input
                      type="file"
                      accept="image/*"
                      className="hidden"
                      onChange={handleWallpaperUpload}
                    />
                  </label>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  {WALLPAPERS.map((wp) => {
                    const selected = state.wallpaperId === wp.id;
                    return (
                      <button
                        key={wp.id}
                        type="button"
                        onClick={() => onSelectWallpaper(wp.id)}
                        className={`p-3.5 rounded-xl text-left border transition-colors cursor-pointer ${
                          selected
                            ? "bg-cyan-500/10 border-cyan-400/60"
                            : "bg-[#0B111C] border-slate-800 hover:border-slate-700"
                        }`}
                      >
                        <div className="flex items-center justify-between">
                          <span className="text-xs font-semibold text-slate-100">
                            {wp.name}
                          </span>
                          {selected && (
                            <span className="text-[11px] font-mono-tabular text-cyan-300">
                              Ativo
                            </span>
                          )}
                        </div>
                        <p className="text-xs text-slate-400 mt-1">{wp.description}</p>
                      </button>
                    );
                  })}
                </div>

                <div className="p-4 rounded-xl bg-[#0B111C] border border-slate-800 space-y-2.5">
                  <div className="flex items-center justify-between">
                    <label
                      htmlFor="hud-opacity-range"
                      className="text-xs font-medium text-slate-200"
                    >
                      Opacidade dos painéis HUD
                    </label>
                    <span className="text-xs font-mono-tabular text-cyan-300">
                      {state.panelOpacity}%
                    </span>
                  </div>
                  <input
                    id="hud-opacity-range"
                    type="range"
                    min={25}
                    max={95}
                    value={state.panelOpacity}
                    onChange={(e) => onChangeOpacity(Number(e.target.value))}
                    className="w-full accent-cyan-400 cursor-pointer"
                  />
                </div>
              </div>

              {/* HUD Accent Tuner */}
              <div className="space-y-4 pb-5 border-b border-slate-800/80">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h3 className="font-display text-sm font-semibold text-slate-100 flex items-center gap-2">
                      <Palette className="w-4 h-4 text-cyan-300" />
                      <span>Sintonizador de Acento HUD (HUD Builder)</span>
                    </h3>
                    <p className="text-xs text-slate-400 mt-0.5">
                      Personalize as cores primária, secundária e o brilho neon das molduras, anéis e núcleo HILM.
                    </p>
                  </div>

                  <label className="flex items-center gap-2 px-3 py-1.5 rounded-lg bg-[#0D1523] border border-slate-700 text-xs font-medium text-slate-200 cursor-pointer select-none">
                    <input
                      type="checkbox"
                      checked={activeHudAccent.enabled}
                      onChange={(e) =>
                        onUpdateHudAccent({
                          ...activeHudAccent,
                          enabled: e.target.checked,
                        })
                      }
                      className="accent-cyan-400 cursor-pointer"
                    />
                    <span>{activeHudAccent.enabled ? "Acento ativo" : "Usar cor do tema"}</span>
                  </label>
                </div>

                <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5">
                  {HUD_ACCENT_PALETTES.map((pal) => {
                    const isCurrent =
                      activeHudAccent.enabled &&
                      activeHudAccent.primaryHex.toUpperCase() === pal.primaryHex.toUpperCase() &&
                      activeHudAccent.secondaryHex.toUpperCase() === pal.secondaryHex.toUpperCase();
                    return (
                      <button
                        key={pal.id}
                        type="button"
                        onClick={() =>
                          onUpdateHudAccent({
                            ...activeHudAccent,
                            enabled: true,
                            primaryHex: pal.primaryHex,
                            secondaryHex: pal.secondaryHex,
                          })
                        }
                        className={`p-3 rounded-xl text-left border transition-colors cursor-pointer flex items-center gap-2.5 ${
                          isCurrent
                            ? "bg-cyan-500/10 border-cyan-400/70"
                            : "bg-[#0B111C] border-slate-800 hover:border-slate-700"
                        }`}
                      >
                        <svg viewBox="0 0 28 16" className="w-7 h-4 shrink-0" aria-hidden="true">
                          <circle cx="8" cy="8" r="6.5" fill={pal.primaryHex} />
                          <circle cx="20" cy="8" r="6.5" fill={pal.secondaryHex} />
                        </svg>
                        <div className="min-w-0">
                          <div className="text-xs font-semibold text-slate-100 truncate">
                            {pal.name}
                          </div>
                          <div className="text-[10px] font-mono-tabular text-slate-400">
                            {pal.primaryHex}
                          </div>
                        </div>
                      </button>
                    );
                  })}
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 p-4 rounded-xl bg-[#0B111C] border border-slate-800">
                  <div className="space-y-1.5">
                    <label
                      htmlFor="hud-primary-color"
                      className="block text-xs font-medium text-slate-200"
                    >
                      Cor Primária HUD
                    </label>
                    <div className="flex items-center gap-2">
                      <input
                        id="hud-primary-color"
                        type="color"
                        value={activeHudAccent.primaryHex}
                        onChange={(e) =>
                          onUpdateHudAccent({
                            ...activeHudAccent,
                            enabled: true,
                            primaryHex: e.target.value.toUpperCase(),
                          })
                        }
                        className="w-10 h-9 rounded border border-slate-700 bg-transparent cursor-pointer"
                      />
                      <span className="text-xs font-mono-tabular text-cyan-300">
                        {activeHudAccent.primaryHex}
                      </span>
                    </div>
                  </div>

                  <div className="space-y-1.5">
                    <label
                      htmlFor="hud-secondary-color"
                      className="block text-xs font-medium text-slate-200"
                    >
                      Cor Secundária HUD
                    </label>
                    <div className="flex items-center gap-2">
                      <input
                        id="hud-secondary-color"
                        type="color"
                        value={activeHudAccent.secondaryHex}
                        onChange={(e) =>
                          onUpdateHudAccent({
                            ...activeHudAccent,
                            enabled: true,
                            secondaryHex: e.target.value.toUpperCase(),
                          })
                        }
                        className="w-10 h-9 rounded border border-slate-700 bg-transparent cursor-pointer"
                      />
                      <span className="text-xs font-mono-tabular text-amber-300">
                        {activeHudAccent.secondaryHex}
                      </span>
                    </div>
                  </div>

                  <div className="space-y-1.5">
                    <div className="flex items-center justify-between">
                      <label
                        htmlFor="hud-glow-range"
                        className="text-xs font-medium text-slate-200"
                      >
                        Brilho / Glow
                      </label>
                      <span className="text-xs font-mono-tabular text-cyan-300">
                        {activeHudAccent.glowIntensity}%
                      </span>
                    </div>
                    <input
                      id="hud-glow-range"
                      type="range"
                      min={0}
                      max={100}
                      value={activeHudAccent.glowIntensity}
                      onChange={(e) =>
                        onUpdateHudAccent({
                          ...activeHudAccent,
                          enabled: true,
                          glowIntensity: Number(e.target.value),
                        })
                      }
                      className="w-full accent-cyan-400 cursor-pointer"
                    />
                  </div>
                </div>
              </div>

              {/* Visual Transitions */}
              <div className="space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h3 className="font-display text-sm font-semibold text-slate-100 flex items-center gap-2">
                      <Sparkles className="w-4 h-4 text-amber-300" />
                      <span>Transições Visuais HILM</span>
                    </h3>
                    <p className="text-xs text-slate-400 mt-0.5">
                      Escolha o estilo e a velocidade com prévia ao vivo antes de aplicar.
                    </p>
                  </div>

                  <label className="flex items-center gap-2 px-3 py-1.5 rounded-lg bg-[#0D1523] border border-slate-700 text-xs font-medium text-slate-200 cursor-pointer select-none">
                    <input
                      type="checkbox"
                      checked={draftTransition.enabled}
                      onChange={(e) => {
                        const next = { ...draftTransition, enabled: e.target.checked };
                        setDraftTransition(next);
                        setTransitionAppliedNotice(false);
                        setPreviewReplaySeq((s) => s + 1);
                      }}
                      className="accent-cyan-400 cursor-pointer"
                    />
                    <span>{draftTransition.enabled ? "Efeitos ativos" : "Efeitos desativados"}</span>
                  </label>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                  {TRANSITION_EFFECTS.map((item) => {
                    const isPreviewSelected = draftTransition.effect === item.id;
                    const isSavedActive =
                      state.transition.enabled && state.transition.effect === item.id;
                    return (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => {
                          setDraftTransition((prev) => ({
                            ...prev,
                            enabled: true,
                            effect: item.id,
                          }));
                          setTransitionAppliedNotice(false);
                          setPreviewReplaySeq((s) => s + 1);
                        }}
                        className={`p-3 rounded-xl text-left border transition-colors cursor-pointer ${
                          isPreviewSelected && draftTransition.enabled
                            ? "bg-cyan-500/10 border-cyan-400/60"
                            : "bg-[#0B111C] border-slate-800 hover:border-slate-700"
                        } ${!draftTransition.enabled ? "opacity-65" : ""}`}
                      >
                        <div className="flex items-center justify-between gap-2">
                          <span className="text-xs font-semibold text-slate-100">
                            {item.name}
                          </span>
                          <span className="text-[10px] font-mono-tabular shrink-0">
                            {isSavedActive ? (
                              <span className="text-emerald-400">Aplicado</span>
                            ) : isPreviewSelected && draftTransition.enabled ? (
                              <span className="text-cyan-300">Em prévia</span>
                            ) : null}
                          </span>
                        </div>
                        <p className="text-[11px] text-slate-400 mt-1 leading-snug">
                          {item.description}
                        </p>
                      </button>
                    );
                  })}
                </div>

                <div className="p-3.5 rounded-xl bg-[#0B111C] border border-slate-800 space-y-2">
                  <div className="flex items-center justify-between">
                    <label
                      htmlFor="hilm-transition-duration"
                      className="text-xs font-medium text-slate-200"
                    >
                      Duração da animação
                    </label>
                    <span className="text-xs font-mono-tabular text-cyan-300">
                      {draftTransition.durationMs} ms
                    </span>
                  </div>
                  <input
                    id="hilm-transition-duration"
                    type="range"
                    min={180}
                    max={600}
                    step={20}
                    disabled={!draftTransition.enabled}
                    value={draftTransition.durationMs}
                    onChange={(e) => {
                      setDraftTransition((prev) => ({
                        ...prev,
                        durationMs: Number(e.target.value),
                      }));
                      setTransitionAppliedNotice(false);
                      setPreviewReplaySeq((s) => s + 1);
                    }}
                    className="w-full accent-cyan-400 cursor-pointer disabled:opacity-50"
                  />
                  <div className="flex justify-between text-[10px] text-slate-500">
                    <span>Rápida (180 ms)</span>
                    <span>Equilibrada (280 ms)</span>
                    <span>Suave (600 ms)</span>
                  </div>
                </div>

                <HilmTransitionPreview
                  config={draftTransition}
                  replayTrigger={previewReplaySeq}
                />

                <div className="flex flex-wrap items-center justify-between gap-3">
                  <span className="text-[11px] text-slate-400">
                    {transitionAppliedNotice
                      ? "Transição aplicada e salva com sucesso."
                      : draftTransition.enabled !== state.transition.enabled ||
                          draftTransition.effect !== state.transition.effect ||
                          draftTransition.durationMs !== state.transition.durationMs
                        ? "Alterações em prévia — clique em Aplicar para salvar no launcher."
                        : !state.transition.enabled
                          ? "Efeitos visuais desativados no momento."
                          : "Preferência atual salva."}
                  </span>

                  <div className="flex items-center gap-2">
                    {draftTransition.enabled && (
                      <button
                        type="button"
                        onClick={() => {
                          const disabled = { ...draftTransition, enabled: false };
                          setDraftTransition(disabled);
                          onUpdateTransition(disabled);
                          setTransitionAppliedNotice(true);
                        }}
                        className="px-3 py-2 rounded-lg bg-slate-900 border border-slate-700 hover:border-amber-400/50 text-xs font-medium text-slate-300 cursor-pointer"
                      >
                        Desativar Efeitos
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => {
                        onUpdateTransition(draftTransition);
                        setTransitionAppliedNotice(true);
                      }}
                      className="px-4 py-2 rounded-lg bg-cyan-500 hover:bg-cyan-400 text-slate-950 text-xs font-semibold cursor-pointer transition-colors"
                    >
                      Aplicar Transição
                    </button>
                  </div>
                </div>
              </div>
            </SettingsFolderAccordion>

            {/* 3. Adaptação inteligente */}
            <SettingsFolderAccordion
              title="Adaptação inteligente"
              summary={`${activeNightAdaptive ? "Noturno 20h–06h ativo" : "Noturno desligado"} · ${Object.keys(activeAppRules).length} regra(s) por app`}
              icon={<Moon className="w-4 h-4 text-cyan-300" />}
              expanded={openFolders.adaptacao}
              onToggle={() => toggleFolder("adaptacao")}
            >
              <div className="space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <p className="text-xs text-slate-400">
                    Altera o estilo do teclado automaticamente entre 20h e 06h ou quando um app específico estiver aberto.
                  </p>

                  <label className="flex items-center gap-2 px-3 py-1.5 rounded-lg bg-[#0D1523] border border-slate-700 text-xs font-medium text-slate-200 cursor-pointer select-none">
                    <input
                      type="checkbox"
                      checked={activeNightAdaptive}
                      onChange={(e) =>
                        onUpdateKeyboardAdaptive({ keyboardNightAdaptive: e.target.checked })
                      }
                      className="accent-cyan-400 cursor-pointer"
                    />
                    <span>Modo Noturno (20h–06h)</span>
                  </label>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div className="space-y-1">
                    <label
                      htmlFor="night-style-select"
                      className="block text-[11px] font-medium text-slate-300"
                    >
                      Estilo no Modo Noturno
                    </label>
                    <select
                      id="night-style-select"
                      value={activeNightStyle}
                      disabled={!activeNightAdaptive}
                      onChange={(e) =>
                        onUpdateKeyboardAdaptive({
                          keyboardNightStyle: e.target.value as Exclude<KeyboardStyleId, "auto">,
                        })
                      }
                      className="w-full h-9 px-2.5 rounded-lg bg-[#070C14] border border-slate-700 text-xs text-slate-100 focus:outline-none focus:border-cyan-400 disabled:opacity-50"
                    >
                      {nonAutoKeyboardStyles.map((st) => (
                        <option key={st.id} value={st.id}>
                          {st.name}
                        </option>
                      ))}
                    </select>
                  </div>

                  <div className="space-y-1">
                    <span className="block text-[11px] font-medium text-slate-300">
                      Adicionar regra por aplicativo
                    </span>
                    <div className="flex items-center gap-1.5">
                      <select
                        aria-label="Aplicativo para regra do teclado"
                        value={newRulePackage}
                        onChange={(e) => setNewRulePackage(e.target.value)}
                        className="flex-1 min-w-0 h-9 px-2 rounded-lg bg-[#070C14] border border-slate-700 text-xs text-slate-100 focus:outline-none focus:border-cyan-400"
                      >
                        {INSTALLED_APPS_CATALOG.map((app) => (
                          <option key={app.packageName} value={app.packageName}>
                            {app.label}
                          </option>
                        ))}
                      </select>
                      <select
                        aria-label="Estilo do teclado para o app"
                        value={newRuleStyle}
                        onChange={(e) =>
                          setNewRuleStyle(e.target.value as Exclude<KeyboardStyleId, "auto">)
                        }
                        className="flex-1 min-w-0 h-9 px-2 rounded-lg bg-[#070C14] border border-slate-700 text-xs text-slate-100 focus:outline-none focus:border-cyan-400"
                      >
                        {nonAutoKeyboardStyles.map((st) => (
                          <option key={st.id} value={st.id}>
                            {st.name}
                          </option>
                        ))}
                      </select>
                      <button
                        type="button"
                        onClick={() => {
                          if (!newRulePackage) return;
                          onUpdateKeyboardAdaptive({
                            keyboardAppRules: {
                              ...activeAppRules,
                              [newRulePackage]: newRuleStyle,
                            },
                          });
                        }}
                        className="h-9 px-2.5 rounded-lg bg-cyan-500/20 border border-cyan-400/60 text-xs font-semibold text-cyan-200 hover:bg-cyan-500/30 shrink-0 cursor-pointer flex items-center gap-1"
                      >
                        <Plus className="w-3.5 h-3.5" />
                        <span>Regra</span>
                      </button>
                    </div>
                  </div>
                </div>

                {Object.keys(activeAppRules).length > 0 && (
                  <div className="space-y-1.5 pt-1">
                    {Object.entries(activeAppRules).map(([pkg, styleId]) => {
                      const appLabel =
                        INSTALLED_APPS_CATALOG.find((a) => a.packageName === pkg)?.label || pkg;
                      const styleLabel =
                        KEYBOARD_STYLES.find((s) => s.id === styleId)?.name || styleId;
                      return (
                        <div
                          key={pkg}
                          className="flex items-center justify-between gap-2 px-3 py-2 rounded-lg bg-[#070C14] border border-slate-800 text-xs"
                        >
                          <div className="min-w-0 flex-1 flex items-center gap-2">
                            <span className="font-semibold text-slate-100 truncate">
                              {appLabel}
                            </span>
                            <span className="text-[11px] font-mono-tabular text-cyan-300 truncate">
                              → {styleLabel}
                            </span>
                          </div>
                          <button
                            type="button"
                            onClick={() => {
                              const next = { ...activeAppRules };
                              delete next[pkg];
                              onUpdateKeyboardAdaptive({ keyboardAppRules: next });
                            }}
                            aria-label={`Remover regra de ${appLabel}`}
                            className="p-1 text-slate-400 hover:text-rose-300 cursor-pointer"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            </SettingsFolderAccordion>

            {/* 4. Snippets e atalhos */}
            <SettingsFolderAccordion
              title="Snippets e atalhos"
              summary={`${activeSnippets.length} snippet(s) offline · Gestos e grade de atalhos`}
              icon={<Zap className="w-4 h-4 text-amber-300" />}
              expanded={openFolders.snippets}
              onToggle={() => toggleFolder("snippets")}
            >
              {/* Offline Snippets */}
              <div className="space-y-3.5 pb-5 border-b border-slate-800/80">
                <div>
                  <h3 className="text-xs font-semibold text-slate-100 flex items-center gap-1.5">
                    <Sparkles className="w-3.5 h-3.5 text-amber-300" />
                    <span>Snippets Offline (/atalho)</span>
                  </h3>
                  <p className="text-[11px] text-slate-400 mt-0.5">
                    Digite <code className="text-cyan-300">/gatilho</code> no teclado e toque na barra de sugestões para expandir textos salvos localmente.
                  </p>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-12 gap-2">
                  <input
                    type="text"
                    value={newSnippetTrigger}
                    onChange={(e) => setNewSnippetTrigger(e.target.value)}
                    placeholder="Gatilho (ex: pix)"
                    className="sm:col-span-3 h-9 px-2.5 rounded-lg bg-[#070C14] border border-slate-700 text-xs font-mono-tabular text-slate-100 placeholder:text-slate-500 focus:outline-none focus:border-cyan-400"
                  />
                  <input
                    type="text"
                    value={newSnippetText}
                    onChange={(e) => setNewSnippetText(e.target.value)}
                    placeholder="Texto completo a inserir…"
                    className="sm:col-span-7 h-9 px-2.5 rounded-lg bg-[#070C14] border border-slate-700 text-xs text-slate-100 placeholder:text-slate-500 focus:outline-none focus:border-cyan-400"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      const cleanTrigger = newSnippetTrigger
                        .trim()
                        .replace(/^\/+/, "")
                        .toLowerCase()
                        .replace(/[^a-z0-9_-]/g, "");
                      const cleanText = newSnippetText.trim();
                      if (!cleanTrigger || !cleanText) return;
                      const filtered = activeSnippets.filter(
                        (s) => s.trigger.toLowerCase() !== cleanTrigger
                      );
                      onUpdateKeyboardSnippets([
                        {
                          id: `snip_${cleanTrigger}_${Date.now()}`,
                          trigger: cleanTrigger,
                          text: cleanText,
                        },
                        ...filtered,
                      ]);
                      setNewSnippetTrigger("");
                      setNewSnippetText("");
                    }}
                    className="sm:col-span-2 h-9 px-3 rounded-lg bg-cyan-500 hover:bg-cyan-400 text-slate-950 text-xs font-semibold flex items-center justify-center gap-1 cursor-pointer"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    <span>Salvar</span>
                  </button>
                </div>

                <div className="space-y-1.5 max-h-[180px] overflow-y-auto hud-scroll">
                  {activeSnippets.map((snip) => (
                    <div
                      key={snip.id}
                      className="flex items-center justify-between gap-2 px-3 py-2 rounded-lg bg-[#070C14] border border-slate-800 text-xs"
                    >
                      <div className="min-w-0 flex-1 flex items-center gap-2.5">
                        <span className="px-2 py-0.5 rounded bg-cyan-500/15 border border-cyan-400/40 font-mono-tabular text-[11px] text-cyan-300 shrink-0">
                          /{snip.trigger}
                        </span>
                        <span className="text-slate-200 truncate">{snip.text}</span>
                      </div>
                      <button
                        type="button"
                        onClick={() =>
                          onUpdateKeyboardSnippets(
                            activeSnippets.filter((item) => item.id !== snip.id)
                          )
                        }
                        aria-label={`Remover snippet /${snip.trigger}`}
                        className="p-1 text-slate-400 hover:text-rose-300 cursor-pointer shrink-0"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  ))}
                </div>
              </div>

              {/* Gestos da Tela Inicial */}
              <div className="space-y-3 pb-5 border-b border-slate-800/80">
                <div>
                  <h3 className="font-display text-sm font-semibold text-slate-100 flex items-center gap-2">
                    <Hand className="w-4 h-4 text-cyan-300" />
                    <span>Gestos da Tela Inicial</span>
                  </h3>
                  <p className="text-xs text-slate-400 mt-0.5">
                    Configure ações rápidas para gestos na Home (teste diretamente na prévia à esquerda e sincronize com o Android).
                  </p>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  {GESTURE_TRIGGER_LABELS.map((item) => (
                    <div
                      key={item.id}
                      className="p-3.5 rounded-xl bg-[#0B111C] border border-slate-800 space-y-2"
                    >
                      <div>
                        <label
                          htmlFor={`gesture-${item.id}`}
                          className="block text-xs font-semibold text-slate-100"
                        >
                          {item.label}
                        </label>
                        <p className="text-[11px] text-slate-400">{item.hint}</p>
                      </div>
                      <select
                        id={`gesture-${item.id}`}
                        value={activeGestures[item.id]}
                        onChange={(e) =>
                          onUpdateGestures({
                            ...activeGestures,
                            [item.id]: e.target.value as LauncherGestureAction,
                          })
                        }
                        className="w-full h-9 px-2.5 rounded-lg bg-[#070C14] border border-slate-700 text-xs text-slate-100 focus:outline-none focus:border-cyan-400"
                      >
                        {GESTURE_ACTION_OPTIONS.map((opt) => (
                          <option key={opt.id} value={opt.id}>
                            {opt.label}
                          </option>
                        ))}
                      </select>
                    </div>
                  ))}
                </div>
              </div>

              {/* Organização Atual da Tela Inicial */}
              <div className="space-y-3">
                <div>
                  <h3 className="font-display text-sm font-semibold text-slate-100">
                    Organização Atual dos Atalhos
                  </h3>
                  <p className="text-xs text-slate-400 mt-0.5">
                    Salva automaticamente no navegador e espelhada em <code className="text-cyan-300">ShortcutStorage.kt</code>.
                  </p>
                </div>

                <div className="overflow-hidden rounded-xl border border-slate-800 bg-[#0A101A]">
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="border-b border-slate-800 text-slate-400">
                        <th className="py-2.5 px-3.5 font-medium">Posição HUD</th>
                        <th className="py-2.5 px-3.5 font-medium">Aplicativo</th>
                        <th className="py-2.5 px-3.5 font-medium">Pacote Android</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-800/70">
                      {SLOT_IDS.map((slotId) => {
                        const slot = state.slots[slotId];
                        const app = slot?.packageName
                          ? INSTALLED_APPS_CATALOG.find(
                              (a) => a.packageName === slot.packageName
                            )
                          : undefined;
                        return (
                          <tr key={slotId} className="text-slate-200">
                            <td className="py-2.5 px-3.5 font-medium">{SLOT_LABELS[slotId]}</td>
                            <td className="py-2.5 px-3.5">
                              {app ? app.label : <span className="text-slate-500">Vazio</span>}
                            </td>
                            <td className="py-2.5 px-3.5 font-mono-tabular text-[11px] text-slate-400">
                              {app ? app.packageName : "—"}
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              </div>
            </SettingsFolderAccordion>

            {/* 5. Ícones */}
            <SettingsFolderAccordion
              title="Ícones"
              summary={`Conjunto ativo: ${state.iconPack}`}
              icon={<LayoutGrid className="w-4 h-4 text-cyan-300" />}
              expanded={openFolders.icones}
              onToggle={() => toggleFolder("icones")}
            >
              <IconPackManagerPanel
                activePackId={state.iconPack}
                activeThemeId={
                  state.themeId === "maya-holographic-presence" ||
                  state.wallpaperId === "maya-holographic-presence"
                    ? "maya-holographic-presence"
                    : state.themeId === "luna-entre-luz-e-sombra" ||
                        state.wallpaperId === "luna-shadow-light"
                      ? "luna-entre-luz-e-sombra"
                      : "default"
                }
                isLunaThemeActive={
                  state.themeId === "luna-entre-luz-e-sombra" ||
                  state.wallpaperId === "luna-shadow-light"
                }
                onSelectIconPack={onSelectIconPack}
              />
            </SettingsFolderAccordion>

            {/* 6. Privacidade */}
            <SettingsFolderAccordion
              title="Privacidade"
              summary="100% local e offline · Backup .JSON e limpeza de dados"
              icon={<ShieldCheck className="w-4 h-4 text-emerald-300" />}
              expanded={openFolders.privacidade}
              onToggle={() => toggleFolder("privacidade")}
            >
              <div className="p-4 rounded-xl bg-[#0B111C] border border-cyan-500/25 space-y-2">
                <div className="text-xs font-semibold text-cyan-300">
                  Processamento 100% Local e Offline
                </div>
                <p className="text-xs text-slate-300 leading-relaxed">
                  O Teclado HILM e o launcher operam sem telemetria, sem rastreamento e sem envio de texto digitado para servidores externos. Snippets, regras por app, histórico local e personalizações permanecem exclusivamente no dispositivo.
                </p>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    try {
                      window.localStorage.removeItem("hilm_cmd_typos_v1");
                      window.localStorage.removeItem("hilm_cmd_time_counts_v1");
                      setPrivacyActionStatus(
                        "Histórico local de aprendizado e buscas limpo com sucesso."
                      );
                    } catch {
                      setPrivacyActionStatus("Não foi possível limpar os dados locais.");
                    }
                  }}
                  className="px-3 py-2 rounded-lg bg-[#0D1523] border border-slate-700 hover:border-amber-400/50 text-xs font-medium text-amber-200 flex items-center gap-1.5 cursor-pointer whitespace-nowrap shrink-0"
                >
                  <Trash2 className="w-3.5 h-3.5 text-amber-300" />
                  <span>Limpar histórico local de buscas</span>
                </button>
                <button
                  type="button"
                  onClick={handleExportLayoutJson}
                  className="px-3 py-2 rounded-lg bg-[#0D1523] border border-slate-700 hover:border-cyan-400/50 text-xs font-medium text-cyan-200 flex items-center gap-1.5 cursor-pointer whitespace-nowrap shrink-0"
                >
                  <Download className="w-3.5 h-3.5 text-cyan-300" />
                  <span>Exportar .JSON</span>
                </button>
                <label className="px-3 py-2 rounded-lg bg-[#0D1523] border border-slate-700 hover:border-cyan-400/50 text-xs font-medium text-slate-200 flex items-center gap-1.5 cursor-pointer whitespace-nowrap shrink-0">
                  <Upload className="w-3.5 h-3.5 text-cyan-300" />
                  <span>Importar .JSON</span>
                  <input
                    type="file"
                    accept=".json,application/json"
                    className="hidden"
                    onChange={handleImportLayoutJson}
                  />
                </label>
                <button
                  type="button"
                  onClick={onResetState}
                  className="px-3 py-2 rounded-lg bg-[#0D1523] border border-slate-700 hover:border-amber-400/50 text-xs font-medium text-amber-300 flex items-center gap-1.5 cursor-pointer whitespace-nowrap shrink-0"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  <span>Restaurar Padrão</span>
                </button>
              </div>

              {(layoutTransferStatus || privacyActionStatus) && (
                <div className="px-3.5 py-2 rounded-lg bg-cyan-950/30 border border-cyan-500/30 text-xs text-cyan-200">
                  {privacyActionStatus || layoutTransferStatus}
                </div>
              )}
            </SettingsFolderAccordion>
          </div>
        )}

        {activeTab === "androidide" && (
          <div className="space-y-6">
            {/* Build Spec Summary */}
            <div className="flex flex-wrap items-center justify-between gap-4 p-4 rounded-xl bg-[#0B111C] border border-slate-800">
              <div className="space-y-1">
                <h2 className="font-display text-base font-semibold text-slate-100">
                  Projeto Android Nativo (Kotlin + ViewBinding)
                </h2>
                <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs font-mono-tabular text-slate-400">
                  <span>Gradle {treeData?.gradleVersion || "8.2"}</span>
                  <span aria-hidden="true">·</span>
                  <span>AGP {treeData?.agpVersion || "8.1.4"}</span>
                  <span aria-hidden="true">·</span>
                  <span>JDK {treeData?.jdkVersion || 17}</span>
                  <span aria-hidden="true">·</span>
                  <span>Compile/Target SDK {treeData?.compileSdk || 33}</span>
                  <span aria-hidden="true">·</span>
                  <span>Min SDK {treeData?.minSdk || 23}</span>
                </div>
              </div>

              <div className="flex flex-wrap items-center gap-2 shrink-0">
                <a
                  href="/api/android-project/download-file?path=analise_viabilidade_voz_hilm.txt"
                  download="analise_viabilidade_voz_hilm.txt"
                  className="px-3.5 py-2.5 rounded-lg bg-slate-800 hover:bg-slate-700 border border-cyan-500/40 text-cyan-200 text-xs font-semibold flex items-center gap-2 whitespace-nowrap shrink-0 transition-colors"
                >
                  <Download className="w-4 h-4" />
                  <span>Baixar Análise Voz (.txt)</span>
                </a>

                <a
                  href="/api/android-project/download-file?path=plano_implementacao_voz_hilm.txt"
                  download="plano_implementacao_voz_hilm.txt"
                  className="px-3.5 py-2.5 rounded-lg bg-slate-800 hover:bg-slate-700 border border-amber-500/40 text-amber-200 text-xs font-semibold flex items-center gap-2 whitespace-nowrap shrink-0 transition-colors"
                >
                  <Download className="w-4 h-4" />
                  <span>Baixar Plano Voz (.txt)</span>
                </a>

                <a
                  href="/api/android-project/download-zip"
                  download="NossoUniversoLauncher-AndroidIDE.zip"
                  className="px-4 py-2.5 rounded-lg bg-cyan-500 hover:bg-cyan-400 text-slate-950 text-xs font-semibold flex items-center gap-2 whitespace-nowrap shrink-0 transition-colors"
                >
                  <Download className="w-4 h-4" />
                  <span>Baixar ZIP AndroidIDE</span>
                </a>
              </div>
            </div>

            {treeError ? (
              <div className="p-4 rounded-xl border border-rose-500/40 bg-rose-950/20 text-xs text-rose-200">
                {treeError}
              </div>
            ) : (
              <div className="grid grid-cols-1 xl:grid-cols-12 gap-4 min-h-[460px]">
                {/* File Tree */}
                <div className="xl:col-span-5 rounded-xl bg-[#0A101A] border border-slate-800 flex flex-col overflow-hidden">
                  <div className="px-3.5 py-2.5 border-b border-slate-800 flex items-center justify-between">
                    <span className="text-xs font-medium text-slate-200 flex items-center gap-1.5">
                      <FolderOpen className="w-3.5 h-3.5 text-cyan-300" />
                      <span>Arquivos do Projeto</span>
                    </span>
                    <span className="text-[11px] font-mono-tabular text-slate-400">
                      {treeData?.files.length ?? 0} itens
                    </span>
                  </div>
                  <div className="flex-1 max-h-[430px] overflow-y-auto p-1.5 space-y-0.5 hud-scroll">
                    {treeData?.files.map((file) => {
                      const active = selectedFilePath === file.path;
                      return (
                        <button
                          key={file.path}
                          type="button"
                          onClick={() => setSelectedFilePath(file.path)}
                          className={`w-full px-2.5 py-1.5 rounded-md text-left text-[11px] font-mono-tabular flex items-center justify-between gap-2 transition-colors cursor-pointer ${
                            active
                              ? "bg-cyan-500/15 text-cyan-200"
                              : "text-slate-300 hover:bg-slate-800/60"
                          }`}
                        >
                          <span className="truncate">{file.path}</span>
                          <span className="text-[10px] text-slate-500 shrink-0">
                            {(file.size / 1024).toFixed(1)}K
                          </span>
                        </button>
                      );
                    })}
                  </div>
                </div>

                {/* Source Viewer */}
                <div className="xl:col-span-7 rounded-xl bg-[#060A11] border border-slate-800 flex flex-col overflow-hidden">
                  <div className="px-3.5 py-2.5 border-b border-slate-800 bg-[#0A101A] flex items-center justify-between gap-2">
                    <span className="text-[11px] font-mono-tabular text-cyan-300 truncate">
                      {selectedFilePath}
                    </span>
                    <a
                      href={`/api/android-project/download-file?path=${encodeURIComponent(selectedFilePath)}`}
                      download={selectedFilePath.split("/").pop() || "arquivo.txt"}
                      className="px-2.5 py-1 rounded-md bg-slate-800 hover:bg-slate-700 border border-slate-700 text-slate-200 text-[11px] font-medium flex items-center gap-1.5 whitespace-nowrap shrink-0 transition-colors"
                    >
                      <Download className="w-3 h-3 text-cyan-300" />
                      <span>Baixar</span>
                    </a>
                  </div>
                  <pre className="flex-1 max-h-[430px] overflow-auto p-4 text-[11.5px] leading-relaxed font-mono-tabular text-slate-200 hud-scroll">
                    {loadingFile ? "Carregando arquivo..." : fileContent}
                  </pre>
                </div>
              </div>
            )}
          </div>
        )}

        {activeTab === "criterios" && (
          <div className="space-y-6">
            <div>
              <h2 className="font-display text-base font-semibold text-slate-100">
                Critérios de Aceitação e Escopo Técnico
              </h2>
              <p className="text-xs text-slate-400 mt-1 leading-relaxed">
                Verificação objetiva do cumprimento da especificação do Projeto Nosso Universo e da limitação inerente ao ambiente web de preview.
              </p>
            </div>

            <div className="space-y-2.5">
              {ACCEPTANCE_CRITERIA.map((item) => (
                <div
                  key={item.id}
                  className="p-4 rounded-xl bg-[#0B111C] border border-slate-800 flex items-start gap-3"
                >
                  {item.status === "implemented" ? (
                    <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
                  ) : (
                    <Clock className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
                  )}
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="text-xs font-semibold text-slate-100">
                        {item.label}
                      </span>
                      <span
                        className={`text-[11px] font-mono-tabular ${
                          item.status === "implemented"
                            ? "text-emerald-400"
                            : "text-amber-300"
                        }`}
                      >
                        {item.status === "implemented"
                          ? "Implementado"
                          : "Requer AndroidIDE / Dispositivo"}
                      </span>
                    </div>
                    <p className="text-xs text-slate-400 mt-1 leading-relaxed">
                      {item.detail}
                    </p>
                  </div>
                </div>
              ))}
            </div>

            <div className="p-4 rounded-xl bg-[#0A101A] border border-slate-800 space-y-2">
              <h3 className="font-display text-sm font-semibold text-cyan-300">
                Instruções para Compilação no AndroidIDE
              </h3>
              <ol className="list-decimal list-inside space-y-1.5 text-xs text-slate-300 leading-relaxed">
                <li>
                  Baixe o arquivo <code className="text-cyan-300">NossoUniversoLauncher-AndroidIDE.zip</code> na aba Projeto AndroidIDE ou pelo botão no topo.
                </li>
                <li>
                  Descompacte o conteúdo e abra a pasta <code className="text-cyan-300">NossoUniversoLauncher</code> no AndroidIDE com JDK 17 configurado.
                </li>
                <li>
                  Confirme que o projeto sincroniza com o Wrapper <code className="text-cyan-300">gradle-8.2-bin.zip</code> e AGP <code className="text-cyan-300">8.1.4</code>.
                </li>
                <li>
                  Compile o APK e instale no smartphone; ao pressionar o botão Início, escolha <strong>Nosso Universo</strong> como launcher padrão.
                </li>
              </ol>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
