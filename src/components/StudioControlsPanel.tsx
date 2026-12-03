import { Download, RotateCcw, Upload } from "lucide-react";
import type { ChangeEvent } from "react";
import type {
  IconPackId,
  KeyboardKeyShape,
  KeyboardStyleId,
  LauncherConfigState,
  LauncherThemeId,
  TransitionEffectId,
} from "../types/launcher";
import {
  HUD_COLOR_PRESETS,
  KEYBOARD_SHAPES,
  KEYBOARD_STYLES,
  THEME_PRESETS,
  TRANSITION_EFFECTS,
} from "../data/launcherData";
import { ICON_PACK_CATALOG } from "../data/iconPackRegistry";

interface StudioControlsPanelProps {
  config: LauncherConfigState;
  onUpdate: (patch: Partial<LauncherConfigState>) => void;
  onSelectTheme: (themeId: LauncherThemeId) => void;
  onResetDefaults: () => void;
  onExportJson: () => void;
  onImportJson: (raw: string) => void;
}

export function StudioControlsPanel({
  config,
  onUpdate,
  onSelectTheme,
  onResetDefaults,
  onExportJson,
  onImportJson,
}: StudioControlsPanelProps) {
  const handleFileImport = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === "string") {
        onImportJson(reader.result);
      }
    };
    reader.readAsText(file);
    e.target.value = "";
  };

  return (
    <div className="space-y-6">
      {/* Themes */}
      <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-5">
        <div className="flex items-center justify-between mb-3">
          <div>
            <h2 className="text-sm font-display font-semibold text-white">
              Temas de Personagem & Comportamento Espacial
            </h2>
            <p className="text-xs text-slate-400">
              Cada tema adapta o posicionamento do Núcleo HILM e a paleta do HUD.
            </p>
          </div>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          {(Object.keys(THEME_PRESETS) as LauncherThemeId[]).map((tid) => {
            const t = THEME_PRESETS[tid];
            const active = config.themeId === tid;
            return (
              <button
                key={tid}
                type="button"
                onClick={() => onSelectTheme(tid)}
                className={`flex items-center gap-3 p-3 rounded-xl border text-left transition-colors cursor-pointer ${
                  active
                    ? "border-cyan-400 bg-cyan-500/10"
                    : "border-slate-800 bg-[#070B14] hover:border-slate-700"
                }`}
              >
                <img
                  src={t.wallpaperUrl}
                  alt={t.name}
                  className="w-12 h-16 rounded-lg object-cover border border-slate-700 shrink-0"
                />
                <div className="min-w-0">
                  <div className="text-xs font-display font-semibold text-white truncate">
                    {t.name}
                  </div>
                  <div className="text-[11px] text-slate-400 line-clamp-2 mt-0.5">
                    {t.subtitle}
                  </div>
                </div>
              </button>
            );
          })}
        </div>
      </section>

      {/* Icon Packs */}
      <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-5">
        <h2 className="text-sm font-display font-semibold text-white mb-1">
          Pacotes de Ícones Universais
        </h2>
        <p className="text-xs text-slate-400 mb-3">
          Coleções em PNG de alta definição e renderizadores procedurais em tempo real.
        </p>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
          {ICON_PACK_CATALOG.map((pack) => {
            const active = config.iconPack === pack.id;
            return (
              <button
                key={pack.id}
                type="button"
                onClick={() => onUpdate({ iconPack: pack.id as IconPackId })}
                className={`p-3 rounded-xl border text-left transition-colors cursor-pointer ${
                  active
                    ? "border-cyan-400 bg-cyan-500/10"
                    : "border-slate-800 bg-[#070B14] hover:border-slate-700"
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-white">{pack.name}</span>
                  <span className="text-[10px] font-mono text-slate-400">
                    {pack.kind === "illustrated" ? "PNG 3D" : "Vetorial"}
                  </span>
                </div>
                <p className="text-[11px] text-slate-400 mt-1 line-clamp-2">
                  {pack.subtitle}
                </p>
              </button>
            );
          })}
        </div>
      </section>

      {/* HUD Builder + Widgets */}
      <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-5 space-y-4">
        <div>
          <h2 className="text-sm font-display font-semibold text-white">
            Construtor de HUD & Widgets
          </h2>
          <p className="text-xs text-slate-400">
            Opacidade dos painéis, brilho do núcleo, cores HEX livres e faixa superior.
          </p>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <label className="block space-y-1.5">
            <div className="flex justify-between text-xs">
              <span className="text-slate-300">Opacidade do HUD</span>
              <span className="font-mono tabular-nums text-cyan-300">{config.hudOpacity}%</span>
            </div>
            <input
              type="range"
              min={25}
              max={95}
              value={config.hudOpacity}
              onChange={(e) => onUpdate({ hudOpacity: Number(e.target.value) })}
              className="w-full accent-cyan-400 cursor-pointer"
            />
          </label>

          <label className="block space-y-1.5">
            <div className="flex justify-between text-xs">
              <span className="text-slate-300">Intensidade de Brilho</span>
              <span className="font-mono tabular-nums text-amber-300">{config.hudGlow}%</span>
            </div>
            <input
              type="range"
              min={0}
              max={100}
              value={config.hudGlow}
              onChange={(e) => onUpdate({ hudGlow: Number(e.target.value) })}
              className="w-full accent-amber-400 cursor-pointer"
            />
          </label>
        </div>

        {/* Color Presets + Custom HEX */}
        <div className="pt-2 border-t border-slate-800/80 space-y-3">
          <div className="flex items-center justify-between">
            <label className="flex items-center gap-2 text-xs text-slate-200 cursor-pointer">
              <input
                type="checkbox"
                checked={config.customColorsEnabled}
                onChange={(e) => onUpdate({ customColorsEnabled: e.target.checked })}
                className="accent-cyan-400"
              />
              <span>Ativar cores HEX personalizadas</span>
            </label>
            <div className="flex items-center gap-1.5">
              {HUD_COLOR_PRESETS.map((preset) => (
                <button
                  key={preset.id}
                  type="button"
                  onClick={() =>
                    onUpdate({
                      customColorsEnabled: true,
                      primaryHex: preset.primaryHex,
                      secondaryHex: preset.secondaryHex,
                    })
                  }
                  className="px-2 py-1 rounded border border-slate-700 bg-[#070B14] text-[10px] font-mono text-slate-200 hover:border-cyan-400 cursor-pointer"
                >
                  {preset.label}
                </button>
              ))}
            </div>
          </div>

          {config.customColorsEnabled && (
            <div className="grid grid-cols-2 gap-3">
              <label className="flex items-center justify-between px-3 py-2 rounded-lg border border-slate-800 bg-[#070B14] text-xs">
                <span className="text-slate-300">Primária</span>
                <input
                  type="color"
                  value={config.primaryHex}
                  onChange={(e) => onUpdate({ primaryHex: e.target.value })}
                  className="w-7 h-6 bg-transparent border-0 cursor-pointer"
                />
              </label>
              <label className="flex items-center justify-between px-3 py-2 rounded-lg border border-slate-800 bg-[#070B14] text-xs">
                <span className="text-slate-300">Secundária</span>
                <input
                  type="color"
                  value={config.secondaryHex}
                  onChange={(e) => onUpdate({ secondaryHex: e.target.value })}
                  className="w-7 h-6 bg-transparent border-0 cursor-pointer"
                />
              </label>
            </div>
          )}
        </div>

        {/* Top HUD Widgets Toggles */}
        <div className="pt-2 border-t border-slate-800/80 flex flex-wrap gap-4 text-xs text-slate-200">
          <label className="flex items-center gap-2 cursor-pointer">
            <input
              type="checkbox"
              checked={config.showClockWidget}
              onChange={(e) => onUpdate({ showClockWidget: e.target.checked })}
              className="accent-cyan-400"
            />
            <span>Relógio HUD</span>
          </label>
          <label className="flex items-center gap-2 cursor-pointer">
            <input
              type="checkbox"
              checked={config.showBatteryWidget}
              onChange={(e) => onUpdate({ showBatteryWidget: e.target.checked })}
              className="accent-cyan-400"
            />
            <span>Bateria HUD</span>
          </label>
          <label className="flex items-center gap-2 cursor-pointer">
            <input
              type="checkbox"
              checked={config.showMediaWidget}
              onChange={(e) => onUpdate({ showMediaWidget: e.target.checked })}
              className="accent-cyan-400"
            />
            <span>Deck de Mídia</span>
          </label>
        </div>
      </section>

      {/* Transitions & Keyboard */}
      <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-5 space-y-4">
        <h2 className="text-sm font-display font-semibold text-white">
          Transições Dimensionais & Teclado HILM
        </h2>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <label className="block space-y-1">
            <span className="text-xs text-slate-300">Efeito de Abertura</span>
            <select
              value={config.transitionEffect}
              onChange={(e) =>
                onUpdate({ transitionEffect: e.target.value as TransitionEffectId })
              }
              className="w-full rounded-lg border border-slate-700 bg-[#070B14] px-3 py-2 text-xs text-slate-100"
            >
              {TRANSITION_EFFECTS.map((ef) => (
                <option key={ef.id} value={ef.id}>
                  {ef.name}
                </option>
              ))}
            </select>
          </label>

          <label className="block space-y-1">
            <div className="flex justify-between text-xs">
              <span className="text-slate-300">Duração</span>
              <span className="font-mono tabular-nums text-cyan-300">
                {config.transitionDurationMs} ms
              </span>
            </div>
            <input
              type="range"
              min={180}
              max={600}
              step={20}
              value={config.transitionDurationMs}
              onChange={(e) => onUpdate({ transitionDurationMs: Number(e.target.value) })}
              className="w-full accent-cyan-400 cursor-pointer mt-2"
            />
          </label>

          <label className="block space-y-1">
            <span className="text-xs text-slate-300">Estilo Visual do Teclado (11 temas)</span>
            <select
              value={config.keyboardStyle}
              onChange={(e) =>
                onUpdate({ keyboardStyle: e.target.value as KeyboardStyleId })
              }
              className="w-full rounded-lg border border-slate-700 bg-[#070B14] px-3 py-2 text-xs text-slate-100"
            >
              {KEYBOARD_STYLES.map((st) => (
                <option key={st.id} value={st.id}>
                  {st.name}
                </option>
              ))}
            </select>
          </label>

          <label className="block space-y-1">
            <span className="text-xs text-slate-300">Formato das Teclas (7 opções)</span>
            <select
              value={config.keyboardShape}
              onChange={(e) =>
                onUpdate({ keyboardShape: e.target.value as KeyboardKeyShape })
              }
              className="w-full rounded-lg border border-slate-700 bg-[#070B14] px-3 py-2 text-xs text-slate-100"
            >
              {KEYBOARD_SHAPES.map((sh) => (
                <option key={sh.id} value={sh.id}>
                  {sh.label}
                </option>
              ))}
            </select>
          </label>
        </div>
      </section>

      {/* JSON Backup & Reset */}
      <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-5 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-sm font-display font-semibold text-white">
            Backup Local (nosso_universo_layout_v2)
          </h2>
          <p className="text-xs text-slate-400">
            Exporte ou restaure sua configuração completa de slots, tema e teclado em JSON.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={onExportJson}
            className="px-3 py-2 rounded-lg border border-slate-700 bg-[#070B14] text-xs font-medium text-slate-200 hover:border-cyan-400 flex items-center gap-1.5 cursor-pointer"
          >
            <Download className="w-3.5 h-3.5 text-cyan-400" />
            Exportar JSON
          </button>
          <label className="px-3 py-2 rounded-lg border border-slate-700 bg-[#070B14] text-xs font-medium text-slate-200 hover:border-cyan-400 flex items-center gap-1.5 cursor-pointer">
            <Upload className="w-3.5 h-3.5 text-amber-400" />
            Importar JSON
            <input type="file" accept=".json,application/json" onChange={handleFileImport} className="hidden" />
          </label>
          <button
            type="button"
            onClick={onResetDefaults}
            className="px-3 py-2 rounded-lg border border-slate-700 bg-[#070B14] text-xs font-medium text-slate-300 hover:text-white flex items-center gap-1.5 cursor-pointer"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            Restaurar Padrão
          </button>
        </div>
      </section>
    </div>
  );
}
