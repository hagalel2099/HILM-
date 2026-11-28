import { useState, type ReactNode } from "react";
import { ClipboardList, Delete, Globe, Keyboard, Pin, Smile, Trash2, X } from "lucide-react";
import { DEFAULT_KEY_SHAPE_BY_STYLE } from "../data/launcherCatalog";
import type {
  KeyboardKeyShapeId,
  KeyboardStyleId,
  LauncherThemeId,
} from "../types/launcher";

interface HilmKeyboardPreviewProps {
  keyboardStyle: KeyboardStyleId;
  keyboardKeyShape: KeyboardKeyShapeId;
  activeThemeId: LauncherThemeId;
  autocorrectEnabled: boolean;
  pressEffectEnabled: boolean;
}

type PreviewPanel = "keys" | "emoji" | "clipboard";

interface PreviewClipItem {
  id: string;
  text: string;
  pinned: boolean;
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

const EMOJI_CATEGORIES = [
  {
    id: "recent",
    icon: "🕒",
    label: "Recentes",
    emojis: ["😀", "😂", "❤️", "👍", "🔥", "✨", "🙏", "😍", "🥳", "😎", "🚀", "✅", "🇧🇷"],
  },
  {
    id: "faces",
    icon: "😀",
    label: "Rostos",
    emojis: [
      "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣",
      "😊", "😉", "😍", "🥰", "😘", "😎", "🤩", "🥳",
      "🤔", "🙄", "😴", "🥺", "😢", "😭", "🤯", "😱",
    ],
  },
  {
    id: "gestures",
    icon: "👍",
    label: "Gestos",
    emojis: [
      "👍", "👎", "👌", "✌️", "🤞", "🤟", "👏", "🙌",
      "🤝", "🙏", "💪", "👀", "❤️", "🧡", "💛", "💙",
      "💜", "🖤", "💔", "❤️‍🔥", "💕", "💖", "💯", "✨",
    ],
  },
  {
    id: "tech",
    icon: "🔥",
    label: "Tech",
    emojis: [
      "🔥", "⚡", "💥", "🎉", "🏆", "🎯", "🎮", "🎧",
      "🎵", "📱", "💻", "⌨️", "💡", "🔑", "🔒", "📌",
      "🚀", "🛸", "🌌", "🌙", "☀️", "⚙️", "✅", "❌",
    ],
  },
];

const INITIAL_CLIPS: PreviewClipItem[] = [
  { id: "c1", text: "Nosso Universo Launcher · HILM", pinned: true },
  { id: "c2", text: "Tudo certo! Já chego aí 🚀", pinned: false },
  { id: "c3", text: "contato@nossouniverso.app", pinned: false },
];

function foldText(input: string) {
  return input
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase();
}

function popLastGrapheme(text: string): string {
  const chars = Array.from(text);
  chars.pop();
  return chars.join("");
}

function getPreviewTokens(effectiveStyle: Exclude<KeyboardStyleId, "auto">) {
  switch (effectiveStyle) {
    case "maya-holographic-presence":
      return {
        tag: "MAYA",
        bg: "from-[#0B0E14] to-[#07090E]",
        topLine: "border-[#F5B942]/45",
        keyFill: "bg-[#151A25] text-[#FFE49E]",
        keyBorder: "border-[#F5B942]/40",
        keyFrameBg: "bg-[#F5B942]/45",
        specialFill: "bg-[#1B1819] text-[#C47A48]",
        specialBorder: "border-[#C47A48]/45",
        specialFrameBg: "bg-[#C47A48]/50",
        actionFill: "bg-[#193052] text-[#38BDF8]",
        actionBorder: "border-[#38BDF8]",
        actionFrameBg: "bg-[#38BDF8]/85",
        underlineKey: "bg-transparent text-[#FFE49E] border-[#F5B942]/45",
        underlineSpecial: "bg-transparent text-[#C47A48] border-[#C47A48]/55",
        underlineAction: "bg-[#193052]/40 text-[#38BDF8] border-[#38BDF8]",
        accentText: "text-[#F5B942]",
        chipPrimary: "bg-[#193052] border-[#F5B942] text-[#F5B942]",
        depthClass: "hilm-key-depth",
        pressClass: "hilm-key-press hilm-key-press-tech",
        fontClass: "",
      };
    case "luna-entre-luz-e-sombra":
      return {
        tag: "LUNA",
        bg: "from-[#060913] to-[#030509]",
        topLine: "border-[#00E5FF]/45",
        keyFill: "bg-[#0E172A] text-[#D9F7FF]",
        keyBorder: "border-[#00E5FF]/35",
        keyFrameBg: "bg-[#00E5FF]/40",
        specialFill: "bg-[#111329] text-[#9BA8D9]",
        specialBorder: "border-[#8B5CF6]/45",
        specialFrameBg: "bg-[#8B5CF6]/55",
        actionFill: "bg-[#162E4E] text-[#00E5FF]",
        actionBorder: "border-[#00E5FF]",
        actionFrameBg: "bg-[#00E5FF]/90",
        underlineKey: "bg-transparent text-[#D9F7FF] border-[#00E5FF]/45",
        underlineSpecial: "bg-transparent text-[#9BA8D9] border-[#8B5CF6]/55",
        underlineAction: "bg-[#162E4E]/45 text-[#00E5FF] border-[#00E5FF]",
        accentText: "text-[#00E5FF]",
        chipPrimary: "bg-[#162E4E] border-[#00E5FF] text-[#00E5FF]",
        depthClass: "hilm-key-depth",
        pressClass: "hilm-key-press hilm-key-press-orbital",
        fontClass: "",
      };
    case "iris-solar":
      return {
        tag: "ÍRIS",
        bg: "from-[#0D0806] to-[#070403]",
        topLine: "border-[#EA580C]/55",
        keyFill: "bg-[#18100C] text-[#FFF3E0]",
        keyBorder: "border-[#EA580C]/40",
        keyFrameBg: "bg-[#EA580C]/45",
        specialFill: "bg-[#120B08] text-[#D69E73]",
        specialBorder: "border-[#F59E0B]/40",
        specialFrameBg: "bg-[#F59E0B]/50",
        actionFill: "bg-[#2F160A] text-[#FBBF24]",
        actionBorder: "border-[#FB923C]",
        actionFrameBg: "bg-[#FB923C]/85",
        underlineKey: "bg-transparent text-[#FFF3E0] border-[#EA580C]/50",
        underlineSpecial: "bg-transparent text-[#D69E73] border-[#F59E0B]/55",
        underlineAction: "bg-[#2F160A]/45 text-[#FBBF24] border-[#FB923C]",
        accentText: "text-[#FB923C]",
        chipPrimary: "bg-[#2F160A] border-[#FB923C] text-[#FBBF24]",
        depthClass: "hilm-key-depth",
        pressClass: "hilm-key-press hilm-key-press-solar",
        fontClass: "",
      };
    case "obsidiana-stealth":
      return {
        tag: "OLED",
        bg: "from-[#000000] to-[#000000]",
        topLine: "border-slate-700/60",
        keyFill: "bg-[#080A0D] text-slate-200",
        keyBorder: "border-slate-800/80",
        keyFrameBg: "bg-slate-700/60",
        specialFill: "bg-[#040507] text-slate-400",
        specialBorder: "border-cyan-500/25",
        specialFrameBg: "bg-cyan-500/35",
        actionFill: "bg-[#0E1722] text-cyan-300",
        actionBorder: "border-cyan-400/70",
        actionFrameBg: "bg-cyan-400/75",
        underlineKey: "bg-transparent text-slate-200 border-slate-700/80",
        underlineSpecial: "bg-transparent text-slate-400 border-cyan-500/40",
        underlineAction: "bg-[#0E1722]/50 text-cyan-300 border-cyan-400",
        accentText: "text-cyan-300",
        chipPrimary: "bg-[#0E1722] border-cyan-400/70 text-cyan-300",
        depthClass: "hilm-key-depth-oled",
        pressClass: "hilm-key-press hilm-key-press-orbital",
        fontClass: "",
      };
    case "hud-tron":
      return {
        tag: "TRON",
        bg: "from-[#030A0F] to-[#02060A]",
        topLine: "border-emerald-400/65",
        keyFill: "bg-[#05121A] text-emerald-100",
        keyBorder: "border-emerald-400/55",
        keyFrameBg: "bg-emerald-400/65",
        specialFill: "bg-[#040E14] text-teal-300",
        specialBorder: "border-cyan-400/50",
        specialFrameBg: "bg-cyan-400/60",
        actionFill: "bg-[#082924] text-emerald-300",
        actionBorder: "border-emerald-400",
        actionFrameBg: "bg-emerald-400",
        underlineKey: "bg-transparent text-emerald-100 border-emerald-400/65",
        underlineSpecial: "bg-transparent text-teal-300 border-cyan-400/60",
        underlineAction: "bg-[#082924]/50 text-emerald-300 border-emerald-400",
        accentText: "text-emerald-300",
        chipPrimary: "bg-[#082924] border-emerald-400 text-emerald-300",
        depthClass: "hilm-key-depth",
        pressClass: "hilm-key-press hilm-key-press-tech",
        fontClass: "",
      };
    case "titanio-liquido":
      return {
        tag: "TITÂNIO",
        bg: "from-[#0F131A] to-[#090C11]",
        topLine: "border-slate-300/45",
        keyFill: "bg-[#1B212C] text-slate-100",
        keyBorder: "border-slate-300/35",
        keyFrameBg: "bg-slate-300/45",
        specialFill: "bg-[#141922] text-slate-300",
        specialBorder: "border-slate-400/40",
        specialFrameBg: "bg-slate-400/45",
        actionFill: "bg-[#1B314A] text-sky-300",
        actionBorder: "border-sky-400",
        actionFrameBg: "bg-sky-400",
        underlineKey: "bg-transparent text-slate-100 border-slate-400/50",
        underlineSpecial: "bg-transparent text-slate-300 border-slate-500/55",
        underlineAction: "bg-[#1B314A]/45 text-sky-300 border-sky-400",
        accentText: "text-slate-200",
        chipPrimary: "bg-[#1B314A] border-slate-200 text-sky-300",
        depthClass: "hilm-key-depth-titanium",
        pressClass: "hilm-key-press hilm-key-press-metallic",
        fontClass: "",
      };
    case "terminal-retro":
      return {
        tag: "TERM",
        bg: "from-[#040904] to-[#020502]",
        topLine: "border-green-500/60",
        keyFill: "bg-[#081308] text-green-300",
        keyBorder: "border-green-500/45",
        keyFrameBg: "bg-green-500/55",
        specialFill: "bg-[#060E06] text-green-400",
        specialBorder: "border-green-400/50",
        specialFrameBg: "bg-green-400/60",
        actionFill: "bg-[#0D2612] text-green-300",
        actionBorder: "border-green-400",
        actionFrameBg: "bg-green-400",
        underlineKey: "bg-transparent text-green-300 border-green-500/60",
        underlineSpecial: "bg-transparent text-green-400 border-green-400/65",
        underlineAction: "bg-[#0D2612]/50 text-green-300 border-green-400",
        accentText: "text-green-400",
        chipPrimary: "bg-[#0D2612] border-green-400 text-green-300",
        depthClass: "hilm-key-depth",
        pressClass: "hilm-key-press hilm-key-press-crt",
        fontClass: "font-mono-tabular",
      };
    case "colmeia-hexagonal":
      return {
        tag: "COLMEIA",
        bg: "from-[#120D05] to-[#080502]",
        topLine: "border-amber-400/65",
        keyFill: "bg-[#221709] text-amber-100",
        keyBorder: "border-amber-400/50",
        keyFrameBg: "bg-amber-400/60",
        specialFill: "bg-[#1A1207] text-amber-300",
        specialBorder: "border-yellow-500/50",
        specialFrameBg: "bg-yellow-500/60",
        actionFill: "bg-[#4A2D0B] text-yellow-300",
        actionBorder: "border-amber-300",
        actionFrameBg: "bg-amber-300",
        underlineKey: "bg-transparent text-amber-100 border-amber-400/55",
        underlineSpecial: "bg-transparent text-amber-300 border-yellow-500/60",
        underlineAction: "bg-[#4A2D0B]/50 text-yellow-300 border-amber-300",
        accentText: "text-amber-300",
        chipPrimary: "bg-[#4A2D0B] border-amber-300 text-yellow-300",
        depthClass: "hilm-key-depth",
        pressClass: "hilm-key-press hilm-key-press-hive",
        fontClass: "",
      };
    case "pixel-8bits":
      return {
        tag: "8-BIT",
        bg: "from-[#0E1330] to-[#070A1C]",
        topLine: "border-cyan-400/70",
        keyFill: "bg-[#171E45] text-slate-50",
        keyBorder: "border-cyan-400/60",
        keyFrameBg: "bg-cyan-400/70",
        specialFill: "bg-[#2A1437] text-pink-300",
        specialBorder: "border-pink-400/60",
        specialFrameBg: "bg-pink-400/70",
        actionFill: "bg-[#3C2B0A] text-yellow-300",
        actionBorder: "border-yellow-300",
        actionFrameBg: "bg-yellow-300",
        underlineKey: "bg-transparent text-slate-50 border-cyan-400/70",
        underlineSpecial: "bg-transparent text-pink-300 border-pink-400/70",
        underlineAction: "bg-[#3C2B0A]/50 text-yellow-300 border-yellow-300",
        accentText: "text-yellow-300",
        chipPrimary: "bg-[#3C2B0A] border-yellow-300 text-yellow-300",
        depthClass: "hilm-key-depth",
        pressClass: "hilm-key-press hilm-key-press-pixel",
        fontClass: "font-mono-tabular",
      };
    case "default":
    default:
      return {
        tag: "HILM",
        bg: "from-[#070D16] to-[#04070C]",
        topLine: "border-cyan-400/45",
        keyFill: "bg-[#111B2B] text-slate-100",
        keyBorder: "border-cyan-400/35",
        keyFrameBg: "bg-cyan-400/40",
        specialFill: "bg-[#0C1524] text-slate-300",
        specialBorder: "border-amber-400/35",
        specialFrameBg: "bg-amber-400/45",
        actionFill: "bg-[#16324A] text-cyan-300",
        actionBorder: "border-cyan-400",
        actionFrameBg: "bg-cyan-400",
        underlineKey: "bg-transparent text-slate-100 border-cyan-400/45",
        underlineSpecial: "bg-transparent text-slate-300 border-amber-400/50",
        underlineAction: "bg-[#16324A]/45 text-cyan-300 border-cyan-400",
        accentText: "text-cyan-300",
        chipPrimary: "bg-[#16324A] border-cyan-400 text-cyan-300",
        depthClass: "hilm-key-depth",
        pressClass: "hilm-key-press hilm-key-press-orbital",
        fontClass: "",
      };
  }
}

const SHAPE_LABELS: Record<Exclude<KeyboardKeyShapeId, "auto">, string> = {
  rounded: "Arredondado",
  chamfered: "Chanfrado 45°",
  pill: "Cápsula",
  square: "Mecânico",
  underline: "Flutuante",
  hexagon: "Colmeia Hexagonal",
  pixel: "Pixel 8-Bits",
};

export function HilmKeyboardPreview({
  keyboardStyle,
  keyboardKeyShape,
  activeThemeId,
  autocorrectEnabled,
  pressEffectEnabled,
}: HilmKeyboardPreviewProps) {
  const [sampleText, setSampleText] = useState("nao ");
  const [shiftActive, setShiftActive] = useState(false);
  const [panel, setPanel] = useState<PreviewPanel>("keys");
  const [emojiCategory, setEmojiCategory] = useState("faces");
  const [recentEmojis, setRecentEmojis] = useState<string[]>(EMOJI_CATEGORIES[0].emojis);
  const [clips, setClips] = useState<PreviewClipItem[]>(INITIAL_CLIPS);

  const effectiveTheme: Exclude<KeyboardStyleId, "auto"> =
    keyboardStyle === "auto" ? activeThemeId : keyboardStyle;
  const effectiveShape: Exclude<KeyboardKeyShapeId, "auto"> =
    keyboardKeyShape === "auto"
      ? DEFAULT_KEY_SHAPE_BY_STYLE[effectiveTheme]
      : keyboardKeyShape;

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
      setSampleText((prev) => popLastGrapheme(prev));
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

  const handleInsertEmoji = (emoji: string) => {
    setSampleText((prev) => `${prev}${emoji}`);
    setRecentEmojis((prev) => [emoji, ...prev.filter((e) => e !== emoji)].slice(0, 16));
  };

  const handleCopyCurrentTextToPreviewClipboard = () => {
    const trimmed = sampleText.trim();
    if (!trimmed) return;
    setClips((prev) => {
      const filtered = prev.filter((c) => c.text !== trimmed);
      const next: PreviewClipItem[] = [
        { id: `c_${Date.now()}`, text: trimmed, pinned: false },
        ...filtered,
      ];
      return next.sort((a, b) => Number(b.pinned) - Number(a.pinned));
    });
  };

  const handleTogglePin = (id: string) => {
    setClips((prev) =>
      prev
        .map((item) => (item.id === id ? { ...item, pinned: !item.pinned } : item))
        .sort((a, b) => Number(b.pinned) - Number(a.pinned))
    );
  };

  const renderKeyButton = (
    keyId: string,
    role: "normal" | "special" | "action",
    flexClass: string,
    content: ReactNode,
    onClick?: () => void,
    extraTextClass = "text-[11px] font-medium"
  ) => {
    const activePressClass = pressEffectEnabled ? themeTokens.pressClass : "";

    if (
      effectiveShape === "chamfered" ||
      effectiveShape === "hexagon" ||
      effectiveShape === "pixel"
    ) {
      const clipClass =
        effectiveShape === "hexagon"
          ? "hilm-key-hexagon"
          : effectiveShape === "pixel"
            ? "hilm-key-pixel"
            : "hilm-key-chamfer";
      const frameBg =
        role === "action"
          ? themeTokens.actionFrameBg
          : role === "special"
            ? themeTokens.specialFrameBg
            : themeTokens.keyFrameBg;
      const faceFill =
        role === "action"
          ? themeTokens.actionFill
          : role === "special"
            ? themeTokens.specialFill
            : themeTokens.keyFill;
      return (
        <button
          key={keyId}
          type="button"
          onClick={onClick}
          className={`h-7 ${flexClass} ${clipClass} p-[1px] ${frameBg} cursor-pointer ${activePressClass}`}
        >
          <span
            className={`${clipClass} w-full h-full flex items-center justify-center ${themeTokens.depthClass} ${faceFill} ${extraTextClass}`}
          >
            {content}
          </span>
        </button>
      );
    }

    if (effectiveShape === "underline") {
      const underlineTone =
        role === "action"
          ? themeTokens.underlineAction
          : role === "special"
            ? themeTokens.underlineSpecial
            : themeTokens.underlineKey;
      return (
        <button
          key={keyId}
          type="button"
          onClick={onClick}
          className={`h-7 ${flexClass} rounded-none border-b-2 ${underlineTone} ${extraTextClass} flex items-center justify-center cursor-pointer ${activePressClass}`}
        >
          {content}
        </button>
      );
    }

    const shapeBox =
      effectiveShape === "pill"
        ? "rounded-full border"
        : effectiveShape === "square"
          ? "rounded-[2px] border border-b-[3px]"
          : "rounded-md border";

    const colorClass =
      role === "action"
        ? `${themeTokens.actionFill} ${themeTokens.actionBorder}`
        : role === "special"
          ? `${themeTokens.specialFill} ${themeTokens.specialBorder}`
          : `${themeTokens.keyFill} ${themeTokens.keyBorder}`;

    return (
      <button
        key={keyId}
        type="button"
        onClick={onClick}
        className={`h-7 ${flexClass} ${shapeBox} ${themeTokens.depthClass} ${colorClass} ${extraTextClass} flex items-center justify-center cursor-pointer ${activePressClass}`}
      >
        {content}
      </button>
    );
  };

  const activeEmojis =
    emojiCategory === "recent"
      ? recentEmojis
      : EMOJI_CATEGORIES.find((c) => c.id === emojiCategory)?.emojis || [];

  return (
    <div className="rounded-xl border border-slate-800 bg-[#060A12] p-3.5 space-y-2.5">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2 min-w-0">
          <Keyboard className={`w-3.5 h-3.5 shrink-0 ${themeTokens.accentText}`} />
          <span className="text-xs font-semibold text-slate-200 truncate">
            Prévia Interativa ({themeTokens.tag} · {SHAPE_LABELS[effectiveShape]})
          </span>
        </div>
        <div className="flex items-center gap-3 shrink-0">
          <button
            type="button"
            onClick={handleCopyCurrentTextToPreviewClipboard}
            className="text-[11px] text-cyan-300/90 hover:text-cyan-200 cursor-pointer"
          >
            Copiar texto
          </button>
          <button
            type="button"
            onClick={() => setSampleText("")}
            className="text-[11px] text-slate-400 hover:text-slate-200 cursor-pointer"
          >
            Limpar
          </button>
        </div>
      </div>

      {/* Simulated Input Field */}
      <div className="rounded-lg bg-[#04070D] border border-slate-800 px-3 py-2 text-xs text-slate-100 min-h-[34px] flex items-center justify-between gap-2">
        <span className="truncate">
          {sampleText || (
            <span className="text-slate-500">
              Toque nas teclas, nos emojis ou na área de transferência abaixo…
            </span>
          )}
        </span>
        <span className={`w-0.5 h-3.5 animate-pulse ${themeTokens.accentText} bg-current shrink-0`} />
      </div>

      {/* Mini HUD Keyboard Frame */}
      <div
        className={`rounded-lg border-t-2 ${themeTokens.topLine} bg-gradient-to-b ${themeTokens.bg} p-2 space-y-1.5 select-none ${themeTokens.fontClass}`}
      >
        {/* Header Suggestion / Tools Strip */}
        <div className="flex items-center justify-between gap-1.5">
          {panel === "keys" ? (
            <div className="flex-1 grid grid-cols-3 gap-1">
              {suggestions.map((word, idx) => (
                <button
                  key={`${word}-${idx}`}
                  type="button"
                  onClick={() => handleApplySuggestion(word)}
                  className={`h-6 rounded border text-[10.5px] font-medium truncate px-1.5 cursor-pointer transition-colors ${
                    idx === 0 && currentWord.length > 0
                      ? themeTokens.chipPrimary
                      : `${themeTokens.specialFill} ${themeTokens.specialBorder}`
                  }`}
                >
                  {word}
                </button>
              ))}
            </div>
          ) : (
            <div
              className={`flex-1 h-6 rounded border px-2 flex items-center text-[10px] font-mono-tabular uppercase tracking-wide ${themeTokens.specialFill} ${themeTokens.specialBorder}`}
            >
              <span className={themeTokens.accentText}>
                {panel === "emoji"
                  ? `EMOJIS · ${EMOJI_CATEGORIES.find((c) => c.id === emojiCategory)?.label || ""}`
                  : `TRANSFERÊNCIA · ${clips.length} ITENS`}
              </span>
            </div>
          )}

          <div className="flex items-center gap-1 shrink-0">
            <button
              type="button"
              onClick={() => setPanel((p) => (p === "emoji" ? "keys" : "emoji"))}
              title="Abrir painel de Emojis"
              className={`w-6 h-6 rounded border flex items-center justify-center cursor-pointer transition-colors ${
                panel === "emoji"
                  ? themeTokens.chipPrimary
                  : `${themeTokens.specialFill} ${themeTokens.specialBorder}`
              }`}
            >
              <Smile className="w-3.5 h-3.5" />
            </button>
            <button
              type="button"
              onClick={() => setPanel((p) => (p === "clipboard" ? "keys" : "clipboard"))}
              title="Abrir Área de Transferência"
              className={`relative w-6 h-6 rounded border flex items-center justify-center cursor-pointer transition-colors ${
                panel === "clipboard"
                  ? themeTokens.chipPrimary
                  : `${themeTokens.specialFill} ${themeTokens.specialBorder}`
              }`}
            >
              <ClipboardList className="w-3.5 h-3.5" />
              {clips.length > 0 && panel !== "clipboard" && (
                <span className="absolute top-0.5 right-0.5 w-1.5 h-1.5 rounded-full bg-cyan-400" />
              )}
            </button>
            <div
              className={`px-1.5 h-6 rounded border flex items-center gap-1 text-[9.5px] font-mono-tabular ${themeTokens.specialFill} ${themeTokens.specialBorder}`}
              title="Tema e formato aplicados ao teclado"
            >
              <Globe className={`w-3 h-3 ${themeTokens.accentText}`} />
              <span className={themeTokens.accentText}>{themeTokens.tag}</span>
            </div>
          </div>
        </div>

        {panel === "keys" && (
          <>
            {KEY_ROWS.map((row, rowIdx) => (
              <div key={rowIdx} className="flex items-center gap-1">
                {row.map((keyLabel) => {
                  const isShift = keyLabel === "⇧";
                  const isBack = keyLabel === "⌫";
                  const isSpecial = isShift || isBack;
                  const display =
                    !isSpecial && shiftActive ? keyLabel.toUpperCase() : keyLabel;
                  const role =
                    isShift && shiftActive
                      ? "action"
                      : isSpecial
                        ? "special"
                        : "normal";
                  return renderKeyButton(
                    keyLabel,
                    role,
                    isSpecial ? "flex-[1.35]" : "flex-1",
                    isBack ? <Delete className="w-3.5 h-3.5" /> : display,
                    () => handleTapKey(keyLabel)
                  );
                })}
              </div>
            ))}

            <div className="flex items-center gap-1">
              {renderKeyButton("sym", "special", "flex-[1.4]", "?123", undefined, "text-[10px] font-medium")}
              {renderKeyButton("comma", "normal", "flex-1", ",", () => handleTapKey(","))}
              {renderKeyButton(
                "space",
                "special",
                "flex-[4.8]",
                "ESPAÇO · PT-BR",
                () => handleTapKey("ESPAÇO"),
                "text-[9.5px] tracking-wider font-medium"
              )}
              {renderKeyButton("dot", "normal", "flex-1", ".", () => handleTapKey("."))}
              {renderKeyButton("ok", "action", "flex-[1.5]", "OK", undefined, "text-[10px] font-semibold")}
            </div>
          </>
        )}

        {panel === "emoji" && (
          <div className="space-y-1.5">
            <div className="grid grid-cols-4 gap-1">
              {EMOJI_CATEGORIES.map((cat) =>
                renderKeyButton(
                  `cat-${cat.id}`,
                  emojiCategory === cat.id ? "action" : "special",
                  "",
                  `${cat.icon} ${cat.label}`,
                  () => setEmojiCategory(cat.id),
                  "text-[10px] font-medium"
                )
              )}
            </div>
            <div className="grid grid-cols-8 gap-1 max-h-[88px] overflow-y-auto hud-scroll py-0.5">
              {activeEmojis.map((em) => (
                <button
                  key={`${emojiCategory}-${em}`}
                  type="button"
                  onClick={() => handleInsertEmoji(em)}
                  className="h-7 rounded hover:bg-white/10 active:scale-90 transition-transform text-base flex items-center justify-center cursor-pointer"
                >
                  {em}
                </button>
              ))}
            </div>
            <div className="flex items-center gap-1">
              {renderKeyButton("abc-em", "special", "flex-[1.5]", "ABC", () => setPanel("keys"), "text-[10px] font-semibold")}
              {renderKeyButton("spc-em", "special", "flex-[4]", "ESPAÇO", () => handleTapKey("ESPAÇO"), "text-[9.5px] tracking-wider")}
              {renderKeyButton("del-em", "special", "flex-[1.5]", <Delete className="w-3.5 h-3.5" />, () => handleTapKey("⌫"))}
            </div>
          </div>
        )}

        {panel === "clipboard" && (
          <div className="space-y-1.5">
            <div className="flex items-center justify-between px-0.5">
              <span className="text-[10px] text-slate-400">
                Toque no item para colar instantaneamente
              </span>
              <button
                type="button"
                onClick={() => setClips((prev) => prev.filter((c) => c.pinned))}
                className="text-[10px] text-amber-300/90 hover:text-amber-200 flex items-center gap-1 cursor-pointer"
              >
                <Trash2 className="w-3 h-3" />
                <span>Limpar soltos</span>
              </button>
            </div>
            <div className="space-y-1 max-h-[88px] overflow-y-auto hud-scroll">
              {clips.length === 0 ? (
                <div className="py-5 text-center text-[11px] text-slate-500">
                  Nenhum item na área de transferência. Use &quot;Copiar texto&quot; acima.
                </div>
              ) : (
                clips.map((item) => (
                  <div
                    key={item.id}
                    className={`flex items-center justify-between gap-1.5 rounded border px-2 py-1 ${
                      item.pinned
                        ? themeTokens.chipPrimary
                        : `${themeTokens.keyFill} ${themeTokens.keyBorder}`
                    }`}
                  >
                    <button
                      type="button"
                      onClick={() => {
                        setSampleText((prev) => `${prev}${item.text}`);
                        setPanel("keys");
                      }}
                      className="flex-1 text-left text-[11px] truncate cursor-pointer"
                    >
                      {item.text}
                    </button>
                    <button
                      type="button"
                      onClick={() => handleTogglePin(item.id)}
                      title={item.pinned ? "Desafixar" : "Fixar item"}
                      className={`p-1 rounded hover:bg-white/10 cursor-pointer ${
                        item.pinned ? themeTokens.accentText : "text-slate-400"
                      }`}
                    >
                      <Pin className="w-3 h-3" />
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        setClips((prev) => prev.filter((c) => c.id !== item.id))
                      }
                      title="Remover"
                      className="p-1 rounded hover:bg-white/10 text-slate-400 hover:text-rose-300 cursor-pointer"
                    >
                      <X className="w-3 h-3" />
                    </button>
                  </div>
                ))
              )}
            </div>
            <div className="flex items-center gap-1">
              {renderKeyButton("abc-cl", "special", "flex-[1.5]", "ABC", () => setPanel("keys"), "text-[10px] font-semibold")}
              {renderKeyButton(
                "paste-top",
                clips.length > 0 ? "action" : "special",
                "flex-[4]",
                clips.length > 0 ? "COLAR RECENTE" : "VAZIO",
                () => {
                  if (clips[0]) {
                    setSampleText((prev) => `${prev}${clips[0].text}`);
                    setPanel("keys");
                  }
                },
                "text-[10px] tracking-wider font-semibold"
              )}
              {renderKeyButton("del-cl", "special", "flex-[1.5]", <Delete className="w-3.5 h-3.5" />, () => handleTapKey("⌫"))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
