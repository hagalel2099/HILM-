import { useEffect, useState } from "react";
import {
  Code2,
  FolderArchive,
  Palette,
  RefreshCw,
  Smartphone,
  Terminal,
} from "lucide-react";
import type {
  LauncherConfigState,
  LauncherThemeId,
  SlotPosition,
} from "./types/launcher";
import { INITIAL_LAUNCHER_CONFIG, THEME_PRESETS } from "./data/launcherData";
import { PhoneLauncherPreview } from "./components/PhoneLauncherPreview";
import { StudioControlsPanel } from "./components/StudioControlsPanel";
import { AndroidProjectExplorer } from "./components/AndroidProjectExplorer";
import { OtaUpdaterPanel } from "./components/OtaUpdaterPanel";

type StudioTab = "simulator" | "customize" | "android" | "ota";

const STORAGE_KEY = "nosso_universo_studio_config_v2";

export function App() {
  const [activeTab, setActiveTab] = useState<StudioTab>("simulator");
  const [editMode, setEditMode] = useState(false);
  const [events, setEvents] = useState<string[]>([
    "Núcleo HILM pronto · Toque no centro para OTA ou duplo toque para Telemetria.",
  ]);

  const [config, setConfig] = useState<LauncherConfigState>(() => {
    try {
      const raw = window.localStorage.getItem(STORAGE_KEY);
      if (raw) {
        const parsed = JSON.parse(raw) as Partial<LauncherConfigState>;
        if (parsed.schema === "nosso_universo_layout_v2" && parsed.slots) {
          return { ...INITIAL_LAUNCHER_CONFIG, ...parsed };
        }
      }
    } catch {
      // Fallback to default launcher layout
    }
    return INITIAL_LAUNCHER_CONFIG;
  });

  useEffect(() => {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(config));
    } catch {
      // Ignore storage quota errors
    }
  }, [config]);

  const logEvent = (msg: string) => {
    const timestamp = new Date().toLocaleTimeString("pt-BR", {
      hour: "2-digit",
      minute: "2-digit",
      second: "2-digit",
    });
    setEvents((prev) => [`[${timestamp}] ${msg}`, ...prev].slice(0, 6));
  };

  const updateConfig = (patch: Partial<LauncherConfigState>) => {
    setConfig((prev) => ({ ...prev, ...patch }));
  };

  const handleSelectTheme = (themeId: LauncherThemeId) => {
    const theme = THEME_PRESETS[themeId];
    setConfig((prev) => ({
      ...prev,
      themeId,
      primaryHex: theme.primaryHex,
      secondaryHex: theme.secondaryHex,
    }));
    logEvent(`Tema alterado para ${theme.name}`);
  };

  const handleSwapSlots = (a: SlotPosition, b: SlotPosition) => {
    setConfig((prev) => {
      const slotA = { ...prev.slots[a], position: b };
      const slotB = { ...prev.slots[b], position: a };
      return {
        ...prev,
        slots: {
          ...prev.slots,
          [a]: slotB,
          [b]: slotA,
        },
      };
    });
  };

  const handleExportJson = () => {
    const blob = new Blob([JSON.stringify(config, null, 2)], {
      type: "application/json",
    });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = "nosso_universo_layout_v2.json";
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
    logEvent("Backup nosso_universo_layout_v2.json exportado");
  };

  const handleImportJson = (raw: string) => {
    try {
      const parsed = JSON.parse(raw) as Partial<LauncherConfigState>;
      if (parsed.schema !== "nosso_universo_layout_v2" || !parsed.slots) {
        logEvent("JSON inválido: esperado esquema nosso_universo_layout_v2");
        return;
      }
      setConfig({ ...INITIAL_LAUNCHER_CONFIG, ...parsed });
      logEvent("Backup JSON restaurado com sucesso");
    } catch {
      logEvent("Erro ao ler arquivo JSON");
    }
  };

  const handleReset = () => {
    setConfig(INITIAL_LAUNCHER_CONFIG);
    logEvent("Configuração restaurada para o padrão HILM");
  };

  return (
    <div className="min-h-screen bg-[#050811] text-slate-100 flex flex-col">
      {/* 3-Zone Top Header Bar */}
      <header className="sticky top-0 z-40 border-b border-slate-800/90 bg-[#060A15]/95">
        <div className="max-w-7xl mx-auto px-3 sm:px-6 py-2.5 flex flex-wrap items-center justify-between gap-3 sm:gap-6">
          {/* Zone 1: Brand Wordmark */}
          <div className="flex items-center gap-2.5 shrink-0">
            <img
              src="/assets/hilm_central_core.png"
              alt="Núcleo HILM"
              className="w-7 h-7 sm:w-8 sm:h-8 object-contain"
            />
            <div className="leading-tight">
              <div className="font-display font-bold text-sm text-white whitespace-nowrap">
                Nosso Universo
              </div>
              <div className="text-[10px] sm:text-[11px] font-mono text-cyan-400 whitespace-nowrap">
                Launcher · Núcleo HILM
              </div>
            </div>
          </div>

          {/* Zone 3 (mobile compact / desktop right): Primary CTA */}
          <a
            href="/api/android-project/download-zip"
            className="md:order-3 inline-flex items-center gap-1.5 px-3 py-1.5 sm:px-3.5 sm:py-2 rounded-lg bg-cyan-500 text-slate-950 font-semibold text-xs hover:bg-cyan-400 transition-colors whitespace-nowrap shrink-0"
          >
            <FolderArchive className="w-3.5 h-3.5" />
            <span>ZIP AndroidIDE</span>
          </a>

          {/* Zone 2: Navigation Tabs */}
          <nav
            aria-label="Seções do Studio"
            className="w-full md:w-auto md:order-2 flex items-center gap-1.5 sm:gap-3 overflow-x-auto pb-0.5 md:pb-0"
          >
            {(
              [
                ["simulator", "Simulador", Smartphone],
                ["customize", "Personalizar", Palette],
                ["android", "Código Android", Code2],
                ["ota", "OTA", RefreshCw],
              ] as const
            ).map(([id, label, Icon]) => {
              const active = activeTab === id;
              return (
                <button
                  key={id}
                  type="button"
                  onClick={() => setActiveTab(id)}
                  className={`px-2.5 py-1.5 rounded-lg text-xs font-medium flex items-center gap-1.5 whitespace-nowrap shrink-0 transition-colors cursor-pointer ${
                    active
                      ? "bg-cyan-500/15 text-cyan-200 border border-cyan-400/50"
                      : "text-slate-400 hover:text-slate-100 border border-slate-800/80 md:border-transparent"
                  }`}
                >
                  <Icon className="w-3.5 h-3.5" />
                  <span>{label}</span>
                </button>
              );
            })}
          </nav>
        </div>
      </header>

      {/* Main Content */}
      <main className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 py-6">
        {activeTab === "simulator" && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
            {/* Left/Center: Interactive Phone Simulator */}
            <div className="lg:col-span-5 flex justify-center">
              <PhoneLauncherPreview
                config={config}
                editMode={editMode}
                onToggleEditMode={() => setEditMode((e) => !e)}
                onSwapSlots={handleSwapSlots}
                onLogEvent={logEvent}
                onOpenOtaTab={() => setActiveTab("ota")}
              />
            </div>

            {/* Right: Quick Controls + Feature Guide + Activity Stream */}
            <div className="lg:col-span-7 space-y-5">
              {/* Quick Theme & Pack Strip */}
              <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-5 space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <h1 className="text-lg font-display font-bold text-white">
                      Prévia Interativa do Launcher HUD
                    </h1>
                    <p className="text-xs text-slate-400 mt-0.5">
                      Teste os 4 temas espaciais, os 19 slots retráteis, o Command HUD em PT-BR e o Teclado HILM integrado.
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => setActiveTab("customize")}
                    className="px-3 py-1.5 rounded-lg border border-slate-700 text-xs text-cyan-300 hover:border-cyan-400 whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    Abrir Construtor HUD
                  </button>
                </div>

                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
                  {(Object.keys(THEME_PRESETS) as LauncherThemeId[]).map((tid) => {
                    const t = THEME_PRESETS[tid];
                    const active = config.themeId === tid;
                    return (
                      <button
                        key={tid}
                        type="button"
                        onClick={() => handleSelectTheme(tid)}
                        className={`rounded-xl border p-2 text-left transition-colors cursor-pointer ${
                          active
                            ? "border-cyan-400 bg-cyan-500/12"
                            : "border-slate-800 bg-[#070B14] hover:border-slate-700"
                        }`}
                      >
                        <img
                          src={t.wallpaperUrl}
                          alt={t.name}
                          className="w-full h-20 object-cover rounded-lg mb-2"
                        />
                        <div className="text-xs font-semibold text-white truncate">
                          {t.name.split(" (")[0]}
                        </div>
                      </button>
                    );
                  })}
                </div>
              </section>

              {/* Interactive Guide */}
              <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-5">
                <h2 className="text-sm font-display font-semibold text-white mb-3">
                  Como interagir com a prévia do aparelho
                </h2>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
                  <div className="rounded-lg border border-slate-800 bg-[#070B14] p-3">
                    <div className="font-semibold text-cyan-300 mb-1">Núcleo HILM Central</div>
                    <p className="text-slate-400 leading-relaxed">
                      Toque 1x para abrir o popover OTA ou dê um duplo toque para abrir o painel de telemetria ao vivo (RAM, CPU sysfs, bateria e rede).
                    </p>
                  </div>
                  <div className="rounded-lg border border-slate-800 bg-[#070B14] p-3">
                    <div className="font-semibold text-cyan-300 mb-1">19 Slots & Pastas</div>
                    <p className="text-slate-400 leading-relaxed">
                      Abra as gavetas do topo e laterais, toque na pasta &ldquo;Dev &amp; Código&rdquo; ou ative &ldquo;HUD&rdquo; no topo da tela para trocar slots de lugar.
                    </p>
                  </div>
                  <div className="rounded-lg border border-slate-800 bg-[#070B14] p-3">
                    <div className="font-semibold text-cyan-300 mb-1">Command HUD + Teclado HILM</div>
                    <p className="text-slate-400 leading-relaxed">
                      Toque no botão central da doca inferior e digite <span className="font-mono text-slate-200">15% de 240</span>, <span className="font-mono text-slate-200">timer 5m</span>, <span className="font-mono text-slate-200">zap</span> ou <span className="font-mono text-slate-200">pix</span>.
                    </p>
                  </div>
                  <div className="rounded-lg border border-slate-800 bg-[#070B14] p-3">
                    <div className="font-semibold text-cyan-300 mb-1">Código Kotlin & Documentação</div>
                    <p className="text-slate-400 leading-relaxed">
                      Acesse a aba <span className="text-slate-200">Código Android</span> para inspecionar as classes reais e o arquivo <span className="font-mono text-slate-200">funcoes_e_diferenciais_launcher.txt</span>.
                    </p>
                  </div>
                </div>
              </section>

              {/* Interaction History */}
              <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-4">
                <div className="flex items-center gap-2 text-xs font-display font-semibold text-slate-200 mb-2">
                  <Terminal className="w-3.5 h-3.5 text-cyan-400" />
                  <span>Eventos da Prévia</span>
                </div>
                <ul className="space-y-1 font-mono text-[11px] tabular-nums text-slate-400">
                  {events.map((ev, i) => (
                    <li key={i} className={i === 0 ? "text-cyan-300" : ""}>
                      {ev}
                    </li>
                  ))}
                </ul>
              </section>
            </div>
          </div>
        )}

        {activeTab === "customize" && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
            <div className="lg:col-span-5 flex justify-center lg:sticky lg:top-22">
              <PhoneLauncherPreview
                config={config}
                editMode={editMode}
                onToggleEditMode={() => setEditMode((e) => !e)}
                onSwapSlots={handleSwapSlots}
                onLogEvent={logEvent}
                onOpenOtaTab={() => setActiveTab("ota")}
              />
            </div>
            <div className="lg:col-span-7">
              <StudioControlsPanel
                config={config}
                onUpdate={updateConfig}
                onSelectTheme={handleSelectTheme}
                onResetDefaults={handleReset}
                onExportJson={handleExportJson}
                onImportJson={handleImportJson}
              />
            </div>
          </div>
        )}

        {activeTab === "android" && <AndroidProjectExplorer />}

        {activeTab === "ota" && <OtaUpdaterPanel />}
      </main>
    </div>
  );
}

export default App;
