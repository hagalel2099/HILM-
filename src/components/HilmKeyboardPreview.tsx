import { useRef, useState, type ReactNode } from "react";
import { ClipboardList, Delete, Globe, Keyboard, Moon, Pin, Smile, Sparkles, Trash2, X } from "lucide-react";
import { DEFAULT_KEY_SHAPE_BY_STYLE, DEFAULT_KEYBOARD_SNIPPETS } from "../data/launcherCatalog";
import type {
  HilmKeyboardSnippet,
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
  snippets?: HilmKeyboardSnippet[];
  nightAdaptive?: boolean;
  nightStyle?: Exclude<KeyboardStyleId, "auto">;
  appRules?: Record<string, Exclude<KeyboardStyleId, "auto">>;
}

type PreviewPanel = "keys" | "emoji" | "clipboard";
type SimContextId =
  | "default"
  | "com.whatsapp"
  | "com.itsaky.androidide"
  | "com.nossouniverso.notes"
  | "night_22";

const SIM_CONTEXTS: { id: SimContextId; label: string }[] = [
  { id: "default", label: "Padrão" },
  { id: "com.whatsapp", label: "WhatsApp" },
  { id: "com.itsaky.androidide", label: "AndroidIDE" },
  { id: "com.nossouniverso.notes", label: "Notas" },
  { id: "night_22", label: "Noturno 22h" },
];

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

const SYMBOL_ROWS = [
  ["1", "2", "3", "4", "5", "6", "7", "8", "9", "0"],
  ["@", "#", "$", "%", "&", "-", "_", "/", "(", ")"],
  ["=", "!", "?", ":", ";", "\"", "'", "+", "⌫"],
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

function isWordLetter(ch: string | undefined): boolean {
  return Boolean(ch && /^\p{L}$/u.test(ch));
}

function extractTokenAtCursor(text: string, cursor: number) {
  const safeCursor = Math.max(0, Math.min(cursor, text.length));
  let start = safeCursor;
  while (start > 0 && isWordLetter(text[start - 1])) {
    start--;
  }
  const afterChar = text[safeCursor];
  return {
    start,
    end: safeCursor,
    token: text.slice(start, safeCursor),
    isEditingMiddle: isWordLetter(afterChar),
  };
}

interface SlashSnippetMatch {
  slashStart: number;
  end: number;
  prefix: string;
}

function extractSlashTokenAtCursor(text: string, cursor: number): SlashSnippetMatch | null {
  const safeCursor = Math.max(0, Math.min(cursor, text.length));
  const afterChar = text[safeCursor];
  if (afterChar && /[a-zA-Z0-9_-]/.test(afterChar)) {
    return null;
  }
  let pos = safeCursor;
  while (pos > 0 && /[a-zA-Z0-9_-]/.test(text[pos - 1])) {
    pos--;
  }
  if (pos === 0 || text[pos - 1] !== "/") return null;
  const slashIndex = pos - 1;
  if (slashIndex > 0 && !/\s/.test(text[slashIndex - 1])) {
    return null;
  }
  return {
    slashStart: slashIndex,
    end: safeCursor,
    prefix: text.slice(pos, safeCursor).toLowerCase(),
  };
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
        tag: "MAYA · CERÂMICA",
        bgClass: "hilm-kb-bg-ceramic",
        topLine: "border-[#F5B942]/60",
        keyFill: "bg-[#171B24] text-[#FFE8AD]",
        keyBorder: "border-[#F5B942]/45",
        keyFrameBg: "bg-[#F5B942]/55",
        specialFill: "bg-[#1C1718] text-[#CF8754]",
        specialBorder: "border-[#C47A48]/50",
        specialFrameBg: "bg-[#C47A48]/55",
        actionFill: "bg-[#153052] text-[#38BDF8]",
        actionBorder: "border-[#38BDF8]",
        actionFrameBg: "bg-[#38BDF8]/90",
        mechSkirtClass: "bg-[#0A0B10] border-[#F5B942]/30",
        underlineKey: "bg-transparent text-[#FFE8AD] border-[#F5B942]/55",
        underlineSpecial: "bg-transparent text-[#CF8754] border-[#C47A48]/60",
        underlineAction: "bg-[#153052]/40 text-[#38BDF8] border-[#38BDF8]",
        underlineExtraClass: "",
        accentText: "text-[#F5B942]",
        chipPrimary: "bg-[#153052] border-[#F5B942] text-[#F5B942]",
        matClass: "hilm-mat-ceramic",
        polyWrapClass: "hilm-poly-wrap",
        pressClass: "hilm-key-press hilm-key-press-tech",
        fontClass: "",
      };
    case "luna-entre-luz-e-sombra":
      return {
        tag: "LUNA · HOLO",
        bgClass: "hilm-kb-bg-holo",
        topLine: "border-[#00E5FF]/55",
        keyFill: "bg-[#0D1B35]/80 text-[#E6FAFF]",
        keyBorder: "border-[#00E5FF]/45",
        keyFrameBg: "bg-[#00E5FF]/50",
        specialFill: "bg-[#121432]/80 text-[#A3B1E6]",
        specialBorder: "border-[#8B5CF6]/55",
        specialFrameBg: "bg-[#8B5CF6]/60",
        actionFill: "bg-[#153459]/85 text-[#67E8F9]",
        actionBorder: "border-[#00E5FF]",
        actionFrameBg: "bg-[#00E5FF]/90",
        mechSkirtClass: "bg-[#070B1E] border-[#8B5CF6]/35",
        underlineKey: "bg-[#0D1B35]/20 text-[#E6FAFF] border-[#00E5FF]/55 shadow-[0_3px_8px_-2px_rgba(0,229,255,0.4)]",
        underlineSpecial: "bg-[#121432]/20 text-[#A3B1E6] border-[#8B5CF6]/65 shadow-[0_3px_8px_-2px_rgba(139,92,246,0.4)]",
        underlineAction: "bg-[#153459]/45 text-[#67E8F9] border-[#00E5FF] shadow-[0_3px_10px_-2px_rgba(0,229,255,0.55)]",
        underlineExtraClass: "",
        accentText: "text-[#00E5FF]",
        chipPrimary: "bg-[#153459] border-[#00E5FF] text-[#00E5FF]",
        matClass: "hilm-mat-holo",
        polyWrapClass: "hilm-poly-wrap",
        pressClass: "hilm-key-press hilm-key-press-orbital",
        fontClass: "",
      };
    case "iris-solar":
      return {
        tag: "ÍRIS · SOLAR",
        bgClass: "hilm-kb-bg-solar",
        topLine: "border-[#EA580C]/65",
        keyFill: "bg-[#1B0F09] text-[#FFF4E2]",
        keyBorder: "border-[#EA580C]/45",
        keyFrameBg: "bg-[#EA580C]/55",
        specialFill: "bg-[#140B07] text-[#E0A06F]",
        specialBorder: "border-[#F59E0B]/45",
        specialFrameBg: "bg-[#F59E0B]/55",
        actionFill: "bg-[#3B1B0B] text-[#FDE047]",
        actionBorder: "border-[#FB923C]",
        actionFrameBg: "bg-[#FB923C]/90",
        mechSkirtClass: "bg-[#0C0503] border-[#EA580C]/35",
        underlineKey: "bg-transparent text-[#FFF4E2] border-[#EA580C]/60 shadow-[0_3px_8px_-3px_rgba(245,158,11,0.45)]",
        underlineSpecial: "bg-transparent text-[#E0A06F] border-[#F59E0B]/60",
        underlineAction: "bg-[#3B1B0B]/50 text-[#FDE047] border-[#FB923C]",
        underlineExtraClass: "",
        accentText: "text-[#FB923C]",
        chipPrimary: "bg-[#3B1B0B] border-[#FB923C] text-[#FDE047]",
        matClass: "hilm-mat-solar",
        polyWrapClass: "hilm-poly-wrap",
        pressClass: "hilm-key-press hilm-key-press-solar",
        fontClass: "",
      };
    case "obsidiana-stealth":
      return {
        tag: "STEALTH · OLED",
        bgClass: "hilm-kb-bg-oled",
        topLine: "border-slate-800/70",
        keyFill: "bg-[#030406] text-[#DCE4EE]",
        keyBorder: "border-slate-800/60",
        keyFrameBg: "bg-slate-800/70",
        specialFill: "bg-[#020304] text-slate-500",
        specialBorder: "border-sky-500/25",
        specialFrameBg: "bg-sky-500/35",
        actionFill: "bg-[#0A121C] text-sky-400",
        actionBorder: "border-sky-400/70",
        actionFrameBg: "bg-sky-400/75",
        mechSkirtClass: "bg-black border-slate-800/50",
        underlineKey: "bg-transparent text-[#DCE4EE] border-slate-700/65",
        underlineSpecial: "bg-transparent text-slate-500 border-sky-500/35",
        underlineAction: "bg-[#0A121C]/45 text-sky-400 border-sky-400/80",
        underlineExtraClass: "!border-b",
        accentText: "text-sky-400",
        chipPrimary: "bg-[#0A121C] border-sky-400/70 text-sky-300",
        matClass: "hilm-mat-oled",
        polyWrapClass: "hilm-poly-wrap-oled",
        pressClass: "hilm-key-press hilm-key-press-orbital",
        fontClass: "",
      };
    case "hud-tron":
      return {
        tag: "TRON · VETORIAL",
        bgClass: "hilm-kb-bg-tron",
        topLine: "border-emerald-400/75",
        keyFill: "bg-[#04161D]/45 text-[#D8FFF0]",
        keyBorder: "border-emerald-400/75",
        keyFrameBg: "bg-emerald-400/80",
        specialFill: "bg-[#031218]/50 text-teal-300",
        specialBorder: "border-cyan-400/65",
        specialFrameBg: "bg-cyan-400/75",
        actionFill: "bg-[#07332C]/70 text-emerald-300",
        actionBorder: "border-emerald-300",
        actionFrameBg: "bg-emerald-300",
        mechSkirtClass: "bg-[#020A0E]/80 border-emerald-400/55",
        underlineKey: "bg-[#04161D]/25 text-[#D8FFF0] border-emerald-400/80 shadow-[inset_0_-3px_0_rgba(34,211,238,0.28)]",
        underlineSpecial: "bg-[#031218]/25 text-teal-300 border-cyan-400/75 shadow-[inset_0_-3px_0_rgba(52,211,153,0.28)]",
        underlineAction: "bg-[#07332C]/55 text-emerald-300 border-emerald-300",
        underlineExtraClass: "",
        accentText: "text-emerald-300",
        chipPrimary: "bg-[#07332C] border-emerald-400 text-emerald-300",
        matClass: "hilm-mat-tron",
        polyWrapClass: "hilm-poly-wrap",
        pressClass: "hilm-key-press hilm-key-press-tech",
        fontClass: "",
      };
    case "titanio-liquido":
      return {
        tag: "TITÂNIO · METAL",
        bgClass: "hilm-kb-bg-titanium",
        topLine: "border-slate-200/65",
        keyFill: "bg-[#2A3342] text-slate-50",
        keyBorder: "border-slate-300/60",
        keyFrameBg: "bg-slate-200/70",
        specialFill: "bg-[#1E2531] text-slate-300",
        specialBorder: "border-slate-400/50",
        specialFrameBg: "bg-slate-300/55",
        actionFill: "bg-[#213B59] text-sky-300",
        actionBorder: "border-sky-300",
        actionFrameBg: "bg-sky-300",
        mechSkirtClass: "bg-[#10151E] border-slate-400/45",
        underlineKey: "bg-transparent text-slate-50 border-slate-300/70 shadow-[0_2px_0_rgba(2,6,12,0.85)]",
        underlineSpecial: "bg-transparent text-slate-300 border-slate-400/60 shadow-[0_2px_0_rgba(2,6,12,0.85)]",
        underlineAction: "bg-[#213B59]/45 text-sky-300 border-sky-300",
        underlineExtraClass: "",
        accentText: "text-slate-100",
        chipPrimary: "bg-[#213B59] border-slate-200 text-sky-200",
        matClass: "hilm-mat-titanium",
        polyWrapClass: "hilm-poly-wrap",
        pressClass: "hilm-key-press hilm-key-press-metallic",
        fontClass: "",
      };
    case "terminal-retro":
      return {
        tag: "TERM://CRT",
        bgClass: "hilm-kb-bg-terminal",
        topLine: "border-green-500/70",
        keyFill: "bg-[#061206] text-green-300",
        keyBorder: "border-green-500/55",
        keyFrameBg: "bg-green-500/65",
        specialFill: "bg-[#050E05] text-green-400",
        specialBorder: "border-green-400/60",
        specialFrameBg: "bg-green-400/70",
        actionFill: "bg-[#0F2D14] text-green-200",
        actionBorder: "border-green-400",
        actionFrameBg: "bg-green-400",
        mechSkirtClass: "bg-[#020602] border-green-500/40",
        underlineKey: "bg-[#061206]/35 text-green-300 border-green-500/70",
        underlineSpecial: "bg-[#050E05]/35 text-green-400 border-green-400/75",
        underlineAction: "bg-[#0F2D14]/55 text-green-200 border-green-400",
        underlineExtraClass: "",
        accentText: "text-green-400",
        chipPrimary: "bg-[#0F2D14] border-green-400 text-green-200",
        matClass: "hilm-mat-terminal",
        polyWrapClass: "hilm-poly-wrap",
        pressClass: "hilm-key-press hilm-key-press-crt",
        fontClass: "font-mono-tabular",
      };
    case "colmeia-hexagonal":
      return {
        tag: "COLMEIA · FAVO",
        bgClass: "hilm-kb-bg-hive",
        topLine: "border-amber-400/75",
        keyFill: "bg-[#241707] text-amber-100",
        keyBorder: "border-amber-400/65",
        keyFrameBg: "bg-amber-400/75",
        specialFill: "bg-[#1A1105] text-amber-300",
        specialBorder: "border-amber-600/60",
        specialFrameBg: "bg-amber-500/65",
        actionFill: "bg-[#543108] text-yellow-200",
        actionBorder: "border-yellow-300",
        actionFrameBg: "bg-yellow-300",
        mechSkirtClass: "bg-[#110902] border-amber-500/45",
        underlineKey: "bg-transparent text-amber-100 border-amber-400/70",
        underlineSpecial: "bg-transparent text-amber-300 border-amber-500/65",
        underlineAction: "bg-[#543108]/55 text-yellow-200 border-yellow-300",
        underlineExtraClass: "",
        accentText: "text-amber-300",
        chipPrimary: "bg-[#543108] border-yellow-300 text-yellow-200",
        matClass: "hilm-mat-hive",
        polyWrapClass: "hilm-poly-wrap",
        pressClass: "hilm-key-press hilm-key-press-hive",
        fontClass: "",
      };
    case "pixel-8bits":
      return {
        tag: "8-BIT // ARCADE",
        bgClass: "hilm-kb-bg-pixel",
        topLine: "border-pink-500",
        keyFill: "bg-[#231B4A] text-white",
        keyBorder: "border-sky-400",
        keyFrameBg: "bg-sky-400",
        specialFill: "bg-[#381B54] text-pink-300",
        specialBorder: "border-pink-400",
        specialFrameBg: "bg-pink-400",
        actionFill: "bg-[#B4235C] text-yellow-200",
        actionBorder: "border-yellow-300",
        actionFrameBg: "bg-yellow-300",
        mechSkirtClass: "bg-[#0D0920] border-sky-400/80",
        underlineKey: "bg-transparent text-white border-transparent border-b-0 text-sky-300",
        underlineSpecial: "bg-transparent text-pink-300 border-transparent border-b-0",
        underlineAction: "bg-[#B4235C]/45 text-yellow-200 border-transparent border-b-0",
        underlineExtraClass: "hilm-rail-pixel",
        accentText: "text-yellow-300",
        chipPrimary: "bg-[#B4235C] border-yellow-300 text-yellow-200",
        matClass: "hilm-mat-pixel",
        polyWrapClass: "hilm-poly-wrap-pixel",
        pressClass: "hilm-key-press-pixel",
        fontClass: "font-mono-tabular",
      };
    case "default":
    default:
      return {
        tag: "HILM · HUD",
        bgClass: "hilm-kb-bg-tactical",
        topLine: "border-cyan-400/55",
        keyFill: "bg-[#111C2D] text-slate-100",
        keyBorder: "border-cyan-400/40",
        keyFrameBg: "bg-cyan-400/50",
        specialFill: "bg-[#0B1422] text-slate-300",
        specialBorder: "border-amber-400/40",
        specialFrameBg: "bg-amber-400/50",
        actionFill: "bg-[#13334F] text-cyan-200",
        actionBorder: "border-cyan-400",
        actionFrameBg: "bg-cyan-400",
        mechSkirtClass: "bg-[#070C15] border-cyan-400/30",
        underlineKey: "bg-transparent text-slate-100 border-cyan-400/50",
        underlineSpecial: "bg-transparent text-slate-300 border-amber-400/55",
        underlineAction: "bg-[#13334F]/45 text-cyan-200 border-cyan-400",
        underlineExtraClass: "",
        accentText: "text-cyan-300",
        chipPrimary: "bg-[#13334F] border-cyan-400 text-cyan-200",
        matClass: "hilm-mat-tactical",
        polyWrapClass: "hilm-poly-wrap",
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

interface LastAutoFix {
  start: number;
  original: string;
  corrected: string;
  endPos: number;
}

export function HilmKeyboardPreview({
  keyboardStyle,
  keyboardKeyShape,
  activeThemeId,
  autocorrectEnabled,
  pressEffectEnabled,
  snippets = DEFAULT_KEYBOARD_SNIPPETS,
  nightAdaptive = false,
  nightStyle = "obsidiana-stealth",
  appRules = {},
}: HilmKeyboardPreviewProps) {
  const inputRef = useRef<HTMLInputElement | null>(null);
  const [sampleText, setSampleText] = useState("nao");
  const [selection, setSelection] = useState<{ start: number; end: number }>({
    start: 3,
    end: 3,
  });
  const [suppressAutoCorrect, setSuppressAutoCorrect] = useState(false);
  const [lastAutoFix, setLastAutoFix] = useState<LastAutoFix | null>(null);
  const [shiftActive, setShiftActive] = useState(false);
  const [symbolMode, setSymbolMode] = useState(false);
  const [simContext, setSimContext] = useState<SimContextId>("default");
  const [panel, setPanel] = useState<PreviewPanel>("keys");
  const [emojiCategory, setEmojiCategory] = useState("faces");
  const [recentEmojis, setRecentEmojis] = useState<string[]>(EMOJI_CATEGORIES[0].emojis);
  const [clips, setClips] = useState<PreviewClipItem[]>(INITIAL_CLIPS);

  const baseTheme: Exclude<KeyboardStyleId, "auto"> =
    keyboardStyle === "auto" ? activeThemeId : keyboardStyle;

  let adaptiveReason: string | null = null;
  let effectiveTheme: Exclude<KeyboardStyleId, "auto"> = baseTheme;

  if (simContext !== "default" && simContext !== "night_22" && appRules[simContext]) {
    effectiveTheme = appRules[simContext];
    adaptiveReason = `Regra: ${SIM_CONTEXTS.find((c) => c.id === simContext)?.label}`;
  } else if (simContext === "night_22") {
    if (nightAdaptive) {
      effectiveTheme = nightStyle;
      adaptiveReason = "Noturno (22:00)";
    } else {
      adaptiveReason = "Noturno desativado";
    }
  } else if (nightAdaptive) {
    const hour = new Date().getHours();
    if (hour >= 20 || hour < 6) {
      effectiveTheme = nightStyle;
      adaptiveReason = "Noturno automático";
    }
  }

  const effectiveShape: Exclude<KeyboardKeyShapeId, "auto"> =
    keyboardKeyShape === "auto"
      ? DEFAULT_KEY_SHAPE_BY_STYLE[effectiveTheme]
      : keyboardKeyShape;

  const themeTokens = getPreviewTokens(effectiveTheme);

  const syncCaret = (pos: number) => {
    setSelection({ start: pos, end: pos });
    requestAnimationFrame(() => {
      const el = inputRef.current;
      if (el && document.activeElement === el) {
        el.setSelectionRange(pos, pos);
      }
    });
  };

  const slashMatch =
    selection.start === selection.end
      ? extractSlashTokenAtCursor(sampleText, selection.start)
      : null;

  const matchingSnippets = slashMatch
    ? snippets
        .filter((s) => s.trigger.toLowerCase().startsWith(slashMatch.prefix))
        .slice(0, 3)
    : [];

  const activeTokenInfo =
    selection.start === selection.end && !slashMatch
      ? extractTokenAtCursor(sampleText, selection.start)
      : { start: selection.start, end: selection.end, token: "", isEditingMiddle: false };
  const currentWord = activeTokenInfo.token;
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

    const selStart = Math.max(0, Math.min(selection.start, sampleText.length));
    const selEnd = Math.max(selStart, Math.min(selection.end, sampleText.length));

    if (raw === "⌫") {
      if (selStart !== selEnd) {
        const nextText = `${sampleText.slice(0, selStart)}${sampleText.slice(selEnd)}`;
        setSampleText(nextText);
        setLastAutoFix(null);
        setSuppressAutoCorrect(true);
        syncCaret(selStart);
        return;
      }

      if (
        lastAutoFix &&
        selStart === lastAutoFix.endPos &&
        sampleText.slice(lastAutoFix.start, selStart) === `${lastAutoFix.corrected} `
      ) {
        const nextText = `${sampleText.slice(0, lastAutoFix.start)}${lastAutoFix.original}${sampleText.slice(selStart)}`;
        const nextCaret = lastAutoFix.start + lastAutoFix.original.length;
        setSampleText(nextText);
        setLastAutoFix(null);
        setSuppressAutoCorrect(true);
        syncCaret(nextCaret);
        return;
      }

      if (selStart === 0) return;
      const before = sampleText.slice(0, selStart);
      const poppedBefore = popLastGrapheme(before);
      const nextText = `${poppedBefore}${sampleText.slice(selEnd)}`;
      const nextCaret = poppedBefore.length;
      const afterToken = extractTokenAtCursor(nextText, nextCaret);
      setSampleText(nextText);
      setLastAutoFix(null);
      setSuppressAutoCorrect(afterToken.token.length > 0);
      syncCaret(nextCaret);
      return;
    }

    if (raw === "ESPAÇO") {
      if (selStart !== selEnd) {
        const nextText = `${sampleText.slice(0, selStart)} ${sampleText.slice(selEnd)}`;
        setSampleText(nextText);
        setLastAutoFix(null);
        setSuppressAutoCorrect(false);
        syncCaret(selStart + 1);
        return;
      }

      const activeSlash = extractSlashTokenAtCursor(sampleText, selStart);
      const tokenInfo = extractTokenAtCursor(sampleText, selStart);
      const match =
        autocorrectEnabled &&
        !activeSlash &&
        !suppressAutoCorrect &&
        !tokenInfo.isEditingMiddle &&
        tokenInfo.token.length >= 2
          ? QUICK_PT_WORDS.find((w) => foldText(w) === foldText(tokenInfo.token))
          : undefined;

      if (match && match !== tokenInfo.token.toLowerCase()) {
        const nextText = `${sampleText.slice(0, tokenInfo.start)}${match} ${sampleText.slice(selStart)}`;
        const nextCaret = tokenInfo.start + match.length + 1;
        setSampleText(nextText);
        setLastAutoFix({
          start: tokenInfo.start,
          original: tokenInfo.token,
          corrected: match,
          endPos: nextCaret,
        });
        setSuppressAutoCorrect(false);
        syncCaret(nextCaret);
      } else {
        const nextText = `${sampleText.slice(0, selStart)} ${sampleText.slice(selStart)}`;
        setSampleText(nextText);
        setLastAutoFix(null);
        setSuppressAutoCorrect(false);
        syncCaret(selStart + 1);
      }
      return;
    }

    const ch = !symbolMode && shiftActive ? raw.toUpperCase() : raw;
    const beforeToken = extractTokenAtCursor(sampleText, selStart);
    const nextText = `${sampleText.slice(0, selStart)}${ch}${sampleText.slice(selEnd)}`;
    const nextCaret = selStart + ch.length;
    setSampleText(nextText);
    setLastAutoFix(null);
    if (beforeToken.isEditingMiddle) {
      setSuppressAutoCorrect(true);
    } else if (!isWordLetter(ch)) {
      setSuppressAutoCorrect(false);
    } else if (beforeToken.token.length === 0) {
      // Starting a brand-new word at a clean word boundary
      setSuppressAutoCorrect(false);
    }
    syncCaret(nextCaret);
    if (!symbolMode && shiftActive) setShiftActive(false);
  };

  const handleApplySuggestion = (word: string) => {
    const selStart = Math.max(0, Math.min(selection.start, sampleText.length));
    const selEnd = Math.max(selStart, Math.min(selection.end, sampleText.length));
    const tokenInfo =
      selStart === selEnd
        ? extractTokenAtCursor(sampleText, selStart)
        : { start: selStart, end: selEnd, token: "", isEditingMiddle: false };
    const nextText = `${sampleText.slice(0, tokenInfo.start)}${word} ${sampleText.slice(selEnd)}`;
    const nextCaret = tokenInfo.start + word.length + 1;
    setSampleText(nextText);
    setLastAutoFix(null);
    setSuppressAutoCorrect(false);
    syncCaret(nextCaret);
  };

  const handleApplySnippet = (snippet: HilmKeyboardSnippet) => {
    if (!slashMatch) return;
    const nextText = `${sampleText.slice(0, slashMatch.slashStart)}${snippet.text}${sampleText.slice(slashMatch.end)}`;
    const nextCaret = slashMatch.slashStart + snippet.text.length;
    setSampleText(nextText);
    setLastAutoFix(null);
    setSuppressAutoCorrect(true);
    syncCaret(nextCaret);
  };

  const handleInsertEmoji = (emoji: string) => {
    const selStart = Math.max(0, Math.min(selection.start, sampleText.length));
    const selEnd = Math.max(selStart, Math.min(selection.end, sampleText.length));
    const nextText = `${sampleText.slice(0, selStart)}${emoji}${sampleText.slice(selEnd)}`;
    setSampleText(nextText);
    setLastAutoFix(null);
    setSuppressAutoCorrect(false);
    syncCaret(selStart + emoji.length);
    setRecentEmojis((prev) => [emoji, ...prev.filter((e) => e !== emoji)].slice(0, 16));
  };

  const handleInsertClipboardText = (clipText: string) => {
    const selStart = Math.max(0, Math.min(selection.start, sampleText.length));
    const selEnd = Math.max(selStart, Math.min(selection.end, sampleText.length));
    const nextText = `${sampleText.slice(0, selStart)}${clipText}${sampleText.slice(selEnd)}`;
    setSampleText(nextText);
    setLastAutoFix(null);
    setSuppressAutoCorrect(false);
    syncCaret(selStart + clipText.length);
    setPanel("keys");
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
    extraTextClass = "text-xs sm:text-[13.5px] font-medium"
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
      const wrapShadow =
        effectiveShape === "pixel" || effectiveTheme === "pixel-8bits"
          ? "hilm-poly-wrap-pixel"
          : themeTokens.polyWrapClass;
      return (
        <button
          key={keyId}
          type="button"
          onMouseDown={(e) => e.preventDefault()}
          onClick={onClick}
          className={`h-10 sm:h-11 ${flexClass} ${wrapShadow} cursor-pointer ${activePressClass}`}
        >
          <span className={`w-full h-full flex ${clipClass} p-[1px] ${frameBg}`}>
            <span
              className={`${clipClass} w-full h-full flex items-center justify-center ${themeTokens.matClass} ${faceFill} ${extraTextClass}`}
            >
              {content}
            </span>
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
          onMouseDown={(e) => e.preventDefault()}
          onClick={onClick}
          className={`h-10 sm:h-11 ${flexClass} rounded-none border-b-2 ${themeTokens.underlineExtraClass} ${underlineTone} ${extraTextClass} flex items-center justify-center cursor-pointer ${activePressClass}`}
        >
          {content}
        </button>
      );
    }

    if (effectiveShape === "square") {
      const faceColorClass =
        role === "action"
          ? `${themeTokens.actionFill} ${themeTokens.actionBorder}`
          : role === "special"
            ? `${themeTokens.specialFill} ${themeTokens.specialBorder}`
            : `${themeTokens.keyFill} ${themeTokens.keyBorder}`;
      return (
        <button
          key={keyId}
          type="button"
          onMouseDown={(e) => e.preventDefault()}
          onClick={onClick}
          className={`h-10 sm:h-11 ${flexClass} ${effectiveTheme === "pixel-8bits" ? "rounded-none" : "rounded-[4px]"} border p-[2px] pb-[3.5px] ${themeTokens.mechSkirtClass} cursor-pointer ${activePressClass}`}
        >
          <span
            className={`w-full h-full ${effectiveTheme === "pixel-8bits" ? "rounded-none" : "rounded-[2.5px]"} border ${themeTokens.matClass} ${faceColorClass} ${extraTextClass} flex items-center justify-center`}
          >
            {content}
          </span>
        </button>
      );
    }

    const shapeBox =
      effectiveShape === "pill"
        ? "rounded-full border"
        : effectiveTheme === "pixel-8bits"
          ? "rounded-none border"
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
        onMouseDown={(e) => e.preventDefault()}
        onClick={onClick}
        className={`h-10 sm:h-11 ${flexClass} ${shapeBox} ${themeTokens.matClass} ${colorClass} ${extraTextClass} flex items-center justify-center cursor-pointer ${activePressClass}`}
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
    <div className="rounded-xl border border-slate-800 bg-[#060A12] p-3.5 sm:p-4 space-y-3">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2 min-w-0">
          <Keyboard className={`w-4 h-4 shrink-0 ${themeTokens.accentText}`} />
          <span className="text-xs sm:text-[13px] font-semibold text-slate-200 truncate">
            Prévia Interativa ({themeTokens.tag} · {SHAPE_LABELS[effectiveShape]})
          </span>
        </div>
        <div className="flex items-center gap-3 shrink-0">
          <button
            type="button"
            onClick={handleCopyCurrentTextToPreviewClipboard}
            className="text-xs text-cyan-300/90 hover:text-cyan-200 cursor-pointer"
          >
            Copiar texto
          </button>
          <button
            type="button"
            onClick={() => {
              setSampleText("");
              setLastAutoFix(null);
              setSuppressAutoCorrect(false);
              syncCaret(0);
            }}
            className="text-xs text-slate-400 hover:text-slate-200 cursor-pointer"
          >
            Limpar
          </button>
        </div>
      </div>

      {/* Context Simulation Strip (Test Adaptive App Rules & Night Mode) */}
      <div className="flex flex-wrap items-center justify-between gap-2 text-[11px]">
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="text-slate-400 mr-0.5">Simular contexto:</span>
          {SIM_CONTEXTS.map((ctx) => {
            const active = simContext === ctx.id;
            const hasRule =
              ctx.id !== "default" && ctx.id !== "night_22" && Boolean(appRules[ctx.id]);
            return (
              <button
                key={ctx.id}
                type="button"
                onClick={() => setSimContext(ctx.id)}
                className={`px-2 py-1 rounded-md border flex items-center gap-1 cursor-pointer transition-colors ${
                  active
                    ? "bg-cyan-500/15 border-cyan-400/60 text-cyan-200"
                    : "bg-[#0B111C] border-slate-800 text-slate-400 hover:text-slate-200"
                }`}
              >
                {ctx.id === "night_22" && <Moon className="w-3 h-3" />}
                <span>{ctx.label}</span>
                {hasRule && (
                  <span className="w-1.5 h-1.5 rounded-full bg-amber-400" title="Regra ativa" />
                )}
              </button>
            );
          })}
        </div>

        <div className="flex items-center gap-2">
          {adaptiveReason && (
            <span className="px-2 py-0.5 rounded bg-amber-500/10 border border-amber-400/35 text-amber-200 font-mono-tabular text-[10px]">
              {adaptiveReason}
            </span>
          )}
          <button
            type="button"
            onClick={() => {
              setSampleText("/pix");
              setLastAutoFix(null);
              setSuppressAutoCorrect(true);
              syncCaret(4);
            }}
            className="px-2 py-0.5 rounded bg-[#0D1523] border border-slate-700 hover:border-cyan-400/50 text-cyan-300 font-mono-tabular text-[10px] flex items-center gap-1 cursor-pointer"
          >
            <Sparkles className="w-3 h-3" />
            <span>Testar /pix</span>
          </button>
        </div>
      </div>

      {/* Interactive Simulated Input Field (supports manual cursor positioning & editing) */}
      <div className="rounded-lg bg-[#04070D] border border-slate-800 focus-within:border-cyan-500/60 px-3 py-2 min-h-[42px] flex items-center gap-2 transition-colors">
        <input
          ref={inputRef}
          type="text"
          value={sampleText}
          onChange={(e) => {
            const nextVal = e.target.value;
            const nextPos = e.target.selectionStart ?? nextVal.length;
            setSampleText(nextVal);
            setSelection({ start: nextPos, end: nextPos });
            setLastAutoFix(null);
            setSuppressAutoCorrect(true);
          }}
          onSelect={(e) => {
            const target = e.currentTarget;
            const start = target.selectionStart ?? sampleText.length;
            const end = target.selectionEnd ?? start;
            if (start !== selection.start || end !== selection.end) {
              setSelection({ start, end });
              setLastAutoFix(null);
              const info = extractTokenAtCursor(sampleText, start);
              setSuppressAutoCorrect(info.token.length > 0 || info.isEditingMiddle);
            }
          }}
          placeholder="Digite /pix, /email ou palavras aqui (use ?123 para símbolos)…"
          className="w-full bg-transparent text-sm text-slate-100 placeholder:text-slate-500 focus:outline-none"
        />
      </div>

      {/* Full Comfort HUD Keyboard Frame */}
      <div
        className={`rounded-lg border-t-2 ${themeTokens.topLine} ${themeTokens.bgClass} p-2.5 sm:p-3 space-y-2 select-none ${themeTokens.fontClass}`}
      >
        {/* Header Suggestion / Snippets / Tools Strip */}
        <div className="flex items-center justify-between gap-2">
          {panel === "keys" ? (
            slashMatch ? (
              <div className="flex-1 grid grid-cols-3 gap-1.5">
                {matchingSnippets.length > 0 ? (
                  matchingSnippets.map((snip, idx) => (
                    <button
                      key={snip.id}
                      type="button"
                      onMouseDown={(e) => e.preventDefault()}
                      onClick={() => handleApplySnippet(snip)}
                      title={`/${snip.trigger} → ${snip.text}`}
                      className={`h-8 sm:h-9 rounded border text-[11px] sm:text-xs font-medium truncate px-2 cursor-pointer transition-colors ${
                        idx === 0
                          ? themeTokens.chipPrimary
                          : `${themeTokens.specialFill} ${themeTokens.specialBorder}`
                      }`}
                    >
                      /{snip.trigger} · {snip.text}
                    </button>
                  ))
                ) : (
                  <div
                    className={`col-span-3 h-8 sm:h-9 rounded border px-2.5 flex items-center text-[11px] truncate ${themeTokens.specialFill} ${themeTokens.specialBorder}`}
                  >
                    <span className="text-slate-400">
                      Nenhum snippet salvo para &quot;/{slashMatch.prefix}&quot;
                    </span>
                  </div>
                )}
              </div>
            ) : (
              <div className="flex-1 grid grid-cols-3 gap-1.5">
                {suggestions.map((word, idx) => (
                  <button
                    key={`${word}-${idx}`}
                    type="button"
                    onMouseDown={(e) => e.preventDefault()}
                    onClick={() => handleApplySuggestion(word)}
                    className={`h-8 sm:h-9 rounded border text-[11px] sm:text-xs font-medium truncate px-2 cursor-pointer transition-colors ${
                      idx === 0 && currentWord.length > 0 && !suppressAutoCorrect
                        ? themeTokens.chipPrimary
                        : `${themeTokens.specialFill} ${themeTokens.specialBorder}`
                    }`}
                  >
                    {word}
                  </button>
                ))}
              </div>
            )
          ) : (
            <div
              className={`flex-1 h-8 sm:h-9 rounded border px-2.5 flex items-center text-[11px] font-mono-tabular uppercase tracking-wide ${themeTokens.specialFill} ${themeTokens.specialBorder}`}
            >
              <span className={themeTokens.accentText}>
                {panel === "emoji"
                  ? `EMOJIS · ${EMOJI_CATEGORIES.find((c) => c.id === emojiCategory)?.label || ""}`
                  : `TRANSFERÊNCIA · ${clips.length} ITENS`}
              </span>
            </div>
          )}

          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              onMouseDown={(e) => e.preventDefault()}
              onClick={() => setPanel((p) => (p === "emoji" ? "keys" : "emoji"))}
              title="Abrir painel de Emojis"
              className={`w-8 sm:w-9 h-8 sm:h-9 rounded border flex items-center justify-center cursor-pointer transition-colors ${
                panel === "emoji"
                  ? themeTokens.chipPrimary
                  : `${themeTokens.specialFill} ${themeTokens.specialBorder}`
              }`}
            >
              <Smile className="w-4 h-4" />
            </button>
            <button
              type="button"
              onMouseDown={(e) => e.preventDefault()}
              onClick={() => setPanel((p) => (p === "clipboard" ? "keys" : "clipboard"))}
              title="Abrir Área de Transferência"
              className={`relative w-8 sm:w-9 h-8 sm:h-9 rounded border flex items-center justify-center cursor-pointer transition-colors ${
                panel === "clipboard"
                  ? themeTokens.chipPrimary
                  : `${themeTokens.specialFill} ${themeTokens.specialBorder}`
              }`}
            >
              <ClipboardList className="w-4 h-4" />
              {clips.length > 0 && panel !== "clipboard" && (
                <span className="absolute top-1 right-1 w-1.5 h-1.5 rounded-full bg-cyan-400" />
              )}
            </button>
            <div
              className={`hidden sm:flex px-2 h-8 sm:h-9 rounded border items-center gap-1.5 text-[10px] font-mono-tabular ${themeTokens.specialFill} ${themeTokens.specialBorder}`}
              title="Tema e formato aplicados ao teclado"
            >
              <Globe className={`w-3.5 h-3.5 ${themeTokens.accentText}`} />
              <span className={themeTokens.accentText}>{themeTokens.tag}</span>
            </div>
          </div>
        </div>

        {panel === "keys" && (
          <>
            {(symbolMode ? SYMBOL_ROWS : KEY_ROWS).map((row, rowIdx) => (
              <div key={`${symbolMode ? "sym" : "alpha"}-${rowIdx}`} className="flex items-center gap-1.5">
                {row.map((keyLabel) => {
                  const isShift = !symbolMode && keyLabel === "⇧";
                  const isBack = keyLabel === "⌫";
                  const isSpecial = isShift || isBack;
                  const display =
                    !isSpecial && !symbolMode && shiftActive
                      ? keyLabel.toUpperCase()
                      : keyLabel;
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
                    isBack ? <Delete className="w-4 h-4" /> : display,
                    () => handleTapKey(keyLabel)
                  );
                })}
              </div>
            ))}

            <div className="flex items-center gap-1.5">
              {renderKeyButton(
                "sym",
                symbolMode ? "action" : "special",
                "flex-[1.4]",
                symbolMode ? "ABC" : "?123",
                () => setSymbolMode((m) => !m),
                "text-[11px] sm:text-xs font-medium"
              )}
              {renderKeyButton("comma", "normal", "flex-1", symbolMode ? "/" : ",", () =>
                handleTapKey(symbolMode ? "/" : ",")
              )}
              {renderKeyButton(
                "space",
                "special",
                "flex-[4.8]",
                "ESPAÇO · PT-BR",
                () => handleTapKey("ESPAÇO"),
                "text-[10.5px] sm:text-xs tracking-wider font-medium"
              )}
              {renderKeyButton("dot", "normal", "flex-1", ".", () => handleTapKey("."))}
              {renderKeyButton(
                "ok",
                "action",
                "flex-[1.5]",
                "OK",
                () => handleTapKey("ESPAÇO"),
                "text-[11px] sm:text-xs font-semibold"
              )}
            </div>
          </>
        )}

        {panel === "emoji" && (
          <div className="space-y-2">
            <div className="grid grid-cols-4 gap-1.5">
              {EMOJI_CATEGORIES.map((cat) =>
                renderKeyButton(
                  `cat-${cat.id}`,
                  emojiCategory === cat.id ? "action" : "special",
                  "",
                  `${cat.icon} ${cat.label}`,
                  () => setEmojiCategory(cat.id),
                  "text-[11px] font-medium"
                )
              )}
            </div>
            <div className="grid grid-cols-8 gap-1.5 max-h-[156px] overflow-y-auto hud-scroll py-0.5">
              {activeEmojis.map((em) => (
                <button
                  key={`${emojiCategory}-${em}`}
                  type="button"
                  onMouseDown={(e) => e.preventDefault()}
                  onClick={() => handleInsertEmoji(em)}
                  className="h-9 rounded hover:bg-white/10 active:scale-90 transition-transform text-lg flex items-center justify-center cursor-pointer"
                >
                  {em}
                </button>
              ))}
            </div>
            <div className="flex items-center gap-1.5">
              {renderKeyButton("abc-em", "special", "flex-[1.5]", "ABC", () => setPanel("keys"), "text-xs font-semibold")}
              {renderKeyButton("spc-em", "special", "flex-[4]", "ESPAÇO", () => handleTapKey("ESPAÇO"), "text-[11px] tracking-wider")}
              {renderKeyButton("del-em", "special", "flex-[1.5]", <Delete className="w-4 h-4" />, () => handleTapKey("⌫"))}
            </div>
          </div>
        )}

        {panel === "clipboard" && (
          <div className="space-y-2">
            <div className="flex items-center justify-between px-0.5">
              <span className="text-[11px] text-slate-400">
                Toque no item para colar instantaneamente
              </span>
              <button
                type="button"
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => setClips((prev) => prev.filter((c) => c.pinned))}
                className="text-[11px] text-amber-300/90 hover:text-amber-200 flex items-center gap-1 cursor-pointer"
              >
                <Trash2 className="w-3.5 h-3.5" />
                <span>Limpar soltos</span>
              </button>
            </div>
            <div className="space-y-1.5 max-h-[156px] overflow-y-auto hud-scroll">
              {clips.length === 0 ? (
                <div className="py-8 text-center text-xs text-slate-500">
                  Nenhum item na área de transferência. Use &quot;Copiar texto&quot; acima.
                </div>
              ) : (
                clips.map((item) => (
                  <div
                    key={item.id}
                    className={`flex items-center justify-between gap-2 rounded border px-2.5 py-1.5 ${
                      item.pinned
                        ? themeTokens.chipPrimary
                        : `${themeTokens.keyFill} ${themeTokens.keyBorder}`
                    }`}
                  >
                    <button
                      type="button"
                      onMouseDown={(e) => e.preventDefault()}
                      onClick={() => handleInsertClipboardText(item.text)}
                      className="flex-1 text-left text-xs truncate cursor-pointer"
                    >
                      {item.text}
                    </button>
                    <button
                      type="button"
                      onMouseDown={(e) => e.preventDefault()}
                      onClick={() => handleTogglePin(item.id)}
                      title={item.pinned ? "Desafixar" : "Fixar item"}
                      className={`p-1 rounded hover:bg-white/10 cursor-pointer ${
                        item.pinned ? themeTokens.accentText : "text-slate-400"
                      }`}
                    >
                      <Pin className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      onMouseDown={(e) => e.preventDefault()}
                      onClick={() =>
                        setClips((prev) => prev.filter((c) => c.id !== item.id))
                      }
                      title="Remover"
                      className="p-1 rounded hover:bg-white/10 text-slate-400 hover:text-rose-300 cursor-pointer"
                    >
                      <X className="w-3.5 h-3.5" />
                    </button>
                  </div>
                ))
              )}
            </div>
            <div className="flex items-center gap-1.5">
              {renderKeyButton("abc-cl", "special", "flex-[1.5]", "ABC", () => setPanel("keys"), "text-xs font-semibold")}
              {renderKeyButton(
                "paste-top",
                clips.length > 0 ? "action" : "special",
                "flex-[4]",
                clips.length > 0 ? "COLAR RECENTE" : "VAZIO",
                () => {
                  if (clips[0]) {
                    handleInsertClipboardText(clips[0].text);
                  }
                },
                "text-[11px] tracking-wider font-semibold"
              )}
              {renderKeyButton("del-cl", "special", "flex-[1.5]", <Delete className="w-4 h-4" />, () => handleTapKey("⌫"))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
