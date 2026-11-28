import { useState } from "react";
import { Delete, Globe, Keyboard } from "lucide-react";
import type { KeyboardStyleId, LauncherThemeId } from "../types/launcher";

interface HilmKeyboardPreviewProps {
  keyboardStyle: KeyboardStyleId;
  activeThemeId: LauncherThemeId;
  autocorrectEnabled: boolean;
}

const KEY_ROWS = [
  ["q", "w", "e", "r", "t", "y", "u", "i", "o", "p"],
  ["a", "s", "d", "f", "g", "h", "j", "k", "l", "ç"],
  ["⇧", "z", "x", "c", "v", "b", "n", "m", "⌫"],
];

const QUICK_PT_WORDS = [
  "não",
  "você",
  "também",
  "então",
  "obrigado",
  "configuração",
  "amanhã",
  "coração",
  "olá",
  "tudo",
  "bom",
  "hoje",
  "agora",
];

function foldText(input: string) {
  return input
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase();
}

function getPreviewTokens(effectiveStyle: Exclude<KeyboardStyleId, "auto">) {
  switch (effectiveStyle) {
    case "maya-holographic-presence":
      return {
        tag: "MAYA",
        bg: "from-[#0B0E14] to-[#07090E]",
        topLine: "border-[#F5B942]/45",
        keyBg: "bg-[#151A25] border-[#F5B942]/35 text-[#FFE49E]",
        specialBg: "bg-[#1B1819] border-[#C47A48]/45 text-[#C47A48]",
        actionBg: "bg-[#193052] border-[#38BDF8] text-[#38BDF8]",
        accentText: "text-[#F5B942]",
        chipPrimary: "bg-[#193052] border-[#F5B942] text-[#F5B942]",
        radius: "rounded",
        fontClass: "",
      };
    case "luna-entre-luz-e-sombra":
      return {
        tag: "LUNA",
        bg: "from-[#060913] to-[#030509]",
        topLine: "border-[#00E5FF]/45",
        keyBg: "bg-[#0E172A] border-[#00E5FF]/35 text-[#D9F7FF]",
        specialBg: "bg-[#111329] border-[#8B5CF6]/45 text-[#9BA8D9]",
        actionBg: "bg-[#162E4E] border-[#00E5FF] text-[#00E5FF]",
        accentText: "text-[#00E5FF]",
        chipPrimary: "bg-[#162E4E] border-[#00E5FF] text-[#00E5FF]",
        radius: "rounded",
        fontClass: "",
      };
    case "iris-solar":
      return {
        tag: "ÍRIS",
        bg: "from-[#0D0806] to-[#070403]",
        topLine: "border-[#EA580C]/55",
        keyBg: "bg-[#18100C] border-[#EA580C]/40 text-[#FFF3E0]",
        specialBg: "bg-[#120B08] border-[#F59E0B]/40 text-[#D69E73]",
        actionBg: "bg-[#2F160A] border-[#FB923C] text-[#FBBF24]",
        accentText: "text-[#FB923C]",
        chipPrimary: "bg-[#2F160A] border-[#FB923C] text-[#FBBF24]",
        radius: "rounded",
        fontClass: "",
      };
    case "obsidiana-stealth":
      return {
        tag: "OLED",
        bg: "from-[#000000] to-[#000000]",
        topLine: "border-slate-700/60",
        keyBg: "bg-[#080A0D] border-slate-800/70 text-slate-200",
        specialBg: "bg-[#040507] border-cyan-500/20 text-slate-500",
        actionBg: "bg-[#0E1722] border-cyan-400/70 text-cyan-300",
        accentText: "text-cyan-300",
        chipPrimary: "bg-[#0E1722] border-cyan-400/70 text-cyan-300",
        radius: "rounded",
        fontClass: "",
      };
    case "hud-tron":
      return {
        tag: "TRON",
        bg: "from-[#030A0F] to-[#02060A]",
        topLine: "border-emerald-400/65",
        keyBg: "bg-[#05121A] border-emerald-400/55 text-emerald-100",
        specialBg: "bg-[#040E14] border-cyan-400/50 text-teal-300",
        actionBg: "bg-[#082924] border-emerald-400 text-emerald-300",
        accentText: "text-emerald-300",
        chipPrimary: "bg-[#082924] border-emerald-400 text-emerald-300",
        radius: "rounded-[3px]",
        fontClass: "",
      };
    case "titanio-liquido":
      return {
        tag: "TITÂNIO",
        bg: "from-[#0F131A] to-[#090C11]",
        topLine: "border-slate-300/45",
        keyBg: "bg-[#1B212C] border-slate-300/35 text-slate-100",
        specialBg: "bg-[#141922] border-slate-400/35 text-slate-400",
        actionBg: "bg-[#1B314A] border-sky-400 text-sky-300",
        accentText: "text-slate-200",
        chipPrimary: "bg-[#1B314A] border-slate-200 text-sky-300",
        radius: "rounded",
        fontClass: "",
      };
    case "terminal-retro":
      return {
        tag: "TERM",
        bg: "from-[#040904] to-[#020502]",
        topLine: "border-green-500/60",
        keyBg: "bg-[#081308] border-green-500/45 text-green-300",
        specialBg: "bg-[#060E06] border-green-400/50 text-green-400",
        actionBg: "bg-[#0D2612] border-green-400 text-green-300",
        accentText: "text-green-400",
        chipPrimary: "bg-[#0D2612] border-green-400 text-green-300",
        radius: "rounded-[2px]",
        fontClass: "font-mono-tabular",
      };
    case "default":
    default:
      return {
        tag: "HILM",
        bg: "from-[#070D16] to-[#04070C]",
        topLine: "border-cyan-400/45",
        keyBg: "bg-[#111B2B] border-cyan-400/30 text-slate-100",
        specialBg: "bg-[#0C1524] border-amber-400/30 text-slate-400",
        actionBg: "bg-[#16324A] border-cyan-400 text-cyan-300",
        accentText: "text-cyan-300",
        chipPrimary: "bg-[#16324A] border-cyan-400 text-cyan-300",
        radius: "rounded",
        fontClass: "",
      };
  }
}

export function HilmKeyboardPreview({
  keyboardStyle,
  activeThemeId,
  autocorrectEnabled,
}: HilmKeyboardPreviewProps) {
  const [sampleText, setSampleText] = useState("nao ");
  const [shiftActive, setShiftActive] = useState(false);

  const effectiveTheme: Exclude<KeyboardStyleId, "auto"> =
    keyboardStyle === "auto" ? activeThemeId : keyboardStyle;

  const themeTokens = getPreviewTokens(effectiveTheme);

  const parts = sampleText.split(" ");
  const currentWord = parts[parts.length - 1] || "";
  const foldedWord = foldText(currentWord);

  const suggestions =
    foldedWord.length > 0
      ? QUICK_PT_WORDS.filter((w) => foldText(w).startsWith(foldedWord)).slice(0, 3)
      : ["você", "não", "obrigado"];

  const handleTapKey = (raw: string) => {
    if (raw === "⇧") {
      setShiftActive((s) => !s);
      return;
    }
    if (raw === "⌫") {
      setSampleText((prev) => prev.slice(0, -1));
      return;
    }
    if (raw === "ESPAÇO") {
      setSampleText((prev) => {
        const lastSpace = prev.lastIndexOf(" ");
        const token = prev.slice(lastSpace + 1);
        const match =
          autocorrectEnabled && token.length >= 2
            ? QUICK_PT_WORDS.find((w) => foldText(w) === foldText(token))
            : undefined;
        if (match && match !== token.toLowerCase()) {
          return `${prev.slice(0, lastSpace + 1)}${match} `;
        }
        return `${prev} `;
      });
      return;
    }
    const ch = shiftActive ? raw.toUpperCase() : raw;
    setSampleText((prev) => `${prev}${ch}`);
    if (shiftActive) setShiftActive(false);
  };

  const handleApplySuggestion = (word: string) => {
    setSampleText((prev) => {
      const lastSpace = prev.lastIndexOf(" ");
      return `${prev.slice(0, lastSpace + 1)}${word} `;
    });
  };

  return (
    <div className="rounded-xl border border-slate-800 bg-[#060A12] p-3.5 space-y-2.5">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2 min-w-0">
          <Keyboard className={`w-3.5 h-3.5 shrink-0 ${themeTokens.accentText}`} />
          <span className="text-xs font-semibold text-slate-200 truncate">
            Prévia Interativa do Teclado
          </span>
        </div>
        <button
          type="button"
          onClick={() => setSampleText("")}
          className="text-[11px] text-slate-400 hover:text-slate-200 cursor-pointer"
        >
          Limpar texto
        </button>
      </div>

      {/* Simulated Input Field */}
      <div className="rounded-lg bg-[#04070D] border border-slate-800 px-3 py-2 text-xs text-slate-100 min-h-[34px] flex items-center justify-between gap-2">
        <span className="truncate">
          {sampleText || (
            <span className="text-slate-500">
              Toque nas teclas abaixo (ex.: digite &quot;nao&quot; + espaço)…
            </span>
          )}
        </span>
        <span className={`w-0.5 h-3.5 animate-pulse ${themeTokens.accentText} bg-current shrink-0`} />
      </div>

      {/* Mini HUD Keyboard Frame */}
      <div
        className={`rounded-lg border-t-2 ${themeTokens.topLine} bg-gradient-to-b ${themeTokens.bg} p-2 space-y-1.5 select-none ${themeTokens.fontClass}`}
      >
        {/* Header Suggestion / Theme Strip */}
        <div className="flex items-center justify-between gap-1.5">
          <div className="flex-1 grid grid-cols-3 gap-1">
            {suggestions.map((word, idx) => (
              <button
                key={`${word}-${idx}`}
                type="button"
                onClick={() => handleApplySuggestion(word)}
                className={`h-6 ${themeTokens.radius} border text-[10.5px] font-medium truncate px-1.5 cursor-pointer transition-colors ${
                  idx === 0 && currentWord.length > 0
                    ? themeTokens.chipPrimary
                    : themeTokens.specialBg
                }`}
              >
                {word}
              </button>
            ))}
          </div>
          <div
            className={`px-1.5 h-6 ${themeTokens.radius} border flex items-center gap-1 text-[9.5px] font-mono-tabular shrink-0 ${themeTokens.specialBg}`}
            title="Tema aplicado ao teclado"
          >
            <Globe className={`w-3 h-3 ${themeTokens.accentText}`} />
            <span className={themeTokens.accentText}>{themeTokens.tag}</span>
          </div>
        </div>

        {/* Key Rows */}
        {KEY_ROWS.map((row, rowIdx) => (
          <div key={rowIdx} className="flex items-center gap-1">
            {row.map((keyLabel) => {
              const isShift = keyLabel === "⇧";
              const isBack = keyLabel === "⌫";
              const isSpecial = isShift || isBack;
              const display =
                !isSpecial && shiftActive ? keyLabel.toUpperCase() : keyLabel;
              return (
                <button
                  key={keyLabel}
                  type="button"
                  onClick={() => handleTapKey(keyLabel)}
                  className={`h-7 ${themeTokens.radius} border text-[11px] font-medium flex items-center justify-center cursor-pointer active:scale-95 transition-transform ${
                    isSpecial ? "flex-[1.35]" : "flex-1"
                  } ${
                    isShift && shiftActive
                      ? themeTokens.actionBg
                      : isSpecial
                        ? themeTokens.specialBg
                        : themeTokens.keyBg
                  }`}
                >
                  {isBack ? <Delete className="w-3.5 h-3.5" /> : display}
                </button>
              );
            })}
          </div>
        ))}

        {/* Bottom Space Row */}
        <div className="flex items-center gap-1">
          <button
            type="button"
            className={`h-7 flex-[1.4] ${themeTokens.radius} border text-[10px] font-medium ${themeTokens.specialBg}`}
          >
            ?123
          </button>
          <button
            type="button"
            onClick={() => handleTapKey(",")}
            className={`h-7 flex-1 ${themeTokens.radius} border text-[11px] font-medium cursor-pointer ${themeTokens.keyBg}`}
          >
            ,
          </button>
          <button
            type="button"
            onClick={() => handleTapKey("ESPAÇO")}
            className={`h-7 flex-[4.8] ${themeTokens.radius} border text-[9.5px] tracking-wider font-medium cursor-pointer active:scale-[0.99] ${themeTokens.specialBg}`}
          >
            ESPAÇO · PT-BR
          </button>
          <button
            type="button"
            onClick={() => handleTapKey(".")}
            className={`h-7 flex-1 ${themeTokens.radius} border text-[11px] font-medium cursor-pointer ${themeTokens.keyBg}`}
          >
            .
          </button>
          <button
            type="button"
            className={`h-7 flex-[1.5] ${themeTokens.radius} border text-[10px] font-semibold ${themeTokens.actionBg}`}
          >
            OK
          </button>
        </div>
      </div>
    </div>
  );
}
