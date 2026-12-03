import type {
  CommandHudResult,
  HudThemePreset,
  InstalledAppItem,
  KeyboardKeyShape,
  KeyboardStyleId,
  LauncherConfigState,
  LauncherThemeId,
  SlotItem,
  SlotPosition,
  TransitionEffectId,
} from "../types/launcher";

export const THEME_PRESETS: Record<LauncherThemeId, HudThemePreset> = {
  default: {
    id: "default",
    name: "Padrão (Núcleo HILM)",
    subtitle: "Comando central com 3 órbitas ativas e acentos ciano & âmbar",
    wallpaperUrl: "/assets/themes/default/wallpaper.jpg",
    primaryHex: "#22D3EE",
    secondaryHex: "#F59E0B",
    coreMode: "center",
  },
  luna: {
    id: "luna",
    name: "Luna (Entre Luz e Sombra)",
    subtitle: "Vidro holográfico azul-cobalto com botão orbital no canto",
    wallpaperUrl: "/assets/themes/luna/wallpaper.png",
    primaryHex: "#00E5FF",
    secondaryHex: "#C47A48",
    coreMode: "orbital-corner",
  },
  maya: {
    id: "maya",
    name: "Maya (Presença Holográfica)",
    subtitle: "Paleta dourado-mel, azul elétrico e cobre com órbitas dedicadas",
    wallpaperUrl: "/assets/themes/maya/wallpaper.jpg",
    primaryHex: "#F59E0B",
    secondaryHex: "#38BDF8",
    coreMode: "center",
  },
  iris: {
    id: "iris",
    name: "Íris Lumen",
    subtitle: "Núcleo flutuando sobre a palma direita com varredura holográfica",
    wallpaperUrl: "/assets/themes/iris/wallpaper.jpg",
    primaryHex: "#FB923C",
    secondaryHex: "#38BDF8",
    coreMode: "palm-anchor",
  },
};

export const HUD_COLOR_PRESETS: Array<{
  id: string;
  label: string;
  primaryHex: string;
  secondaryHex: string;
}> = [
  { id: "hilm", label: "HILM", primaryHex: "#22D3EE", secondaryHex: "#F59E0B" },
  { id: "luna", label: "Luna", primaryHex: "#00E5FF", secondaryHex: "#C47A48" },
  { id: "maya", label: "Maya", primaryHex: "#F59E0B", secondaryHex: "#38BDF8" },
  { id: "tron", label: "Tron", primaryHex: "#38BDF8", secondaryHex: "#F97316" },
  { id: "iris", label: "Íris", primaryHex: "#FB923C", secondaryHex: "#22D3EE" },
];

export const SAMPLE_APPS: InstalledAppItem[] = [
  {
    packageName: "com.whatsapp",
    label: "WhatsApp",
    category: "communication",
    iconKey: "chat",
    accentHex: "#22C55E",
    notifications: 3,
    aliases: ["zap", "whats", "mensagens", "conversa"],
    dynamicShortcuts: ["Nova conversa", "Grupo Família", "Arquivadas"],
  },
  {
    packageName: "com.nu.production",
    label: "Nubank",
    category: "finance",
    iconKey: "bank",
    accentHex: "#A855F7",
    notifications: 1,
    aliases: ["pix", "banco", "roxo", "conta", "cartao"],
    dynamicShortcuts: ["Área Pix", "Pagar boleto", "Cartão virtual"],
  },
  {
    packageName: "com.spotify.music",
    label: "Spotify",
    category: "media",
    iconKey: "music",
    accentHex: "#10B981",
    notifications: 0,
    aliases: ["musica", "som", "playlist", "audio"],
    dynamicShortcuts: ["Descobertas da Semana", "Curtidas"],
  },
  {
    packageName: "com.android.chrome",
    label: "Chrome",
    category: "utilities",
    iconKey: "globe",
    accentHex: "#38BDF8",
    notifications: 0,
    aliases: ["navegador", "internet", "browser", "web"],
    dynamicShortcuts: ["Nova aba", "Aba anônima"],
  },
  {
    packageName: "com.instagram.android",
    label: "Instagram",
    category: "communication",
    iconKey: "instagram",
    accentHex: "#EC4899",
    notifications: 2,
    aliases: ["insta", "reels", "stories"],
    dynamicShortcuts: ["Novo story", "Mensagens Direct"],
  },
  {
    packageName: "com.google.android.youtube",
    label: "YouTube",
    category: "media",
    iconKey: "youtube",
    accentHex: "#EF4444",
    notifications: 1,
    aliases: ["videos", "yt", "shorts"],
    dynamicShortcuts: ["Inscrições", "Shorts"],
  },
  {
    packageName: "com.discord",
    label: "Discord",
    category: "communication",
    iconKey: "discord",
    accentHex: "#6366F1",
    notifications: 5,
    aliases: ["dc", "call", "servidor"],
    dynamicShortcuts: ["Canal de Voz", "Menções"],
  },
  {
    packageName: "com.android.dialer",
    label: "Telefone",
    category: "communication",
    iconKey: "phone",
    accentHex: "#38BDF8",
    notifications: 0,
    aliases: ["ligar", "discador", "chamada", "tel"],
    dynamicShortcuts: ["Discar número", "Chamadas recentes"],
  },
  {
    packageName: "com.google.android.apps.messaging",
    label: "Mensagens",
    category: "communication",
    iconKey: "message",
    accentHex: "#0EA5E9",
    notifications: 0,
    aliases: ["sms", "codigo"],
    dynamicShortcuts: ["Nova mensagem"],
  },
  {
    packageName: "com.android.camera2",
    label: "Câmera",
    category: "media",
    iconKey: "camera",
    accentHex: "#22D3EE",
    notifications: 0,
    aliases: ["foto", "selfie", "gravar"],
    dynamicShortcuts: ["Modo Retrato", "Gravar Vídeo"],
  },
  {
    packageName: "com.google.android.apps.photos",
    label: "Galeria",
    category: "media",
    iconKey: "image",
    accentHex: "#F59E0B",
    notifications: 0,
    aliases: ["fotos", "imagens", "album"],
    dynamicShortcuts: ["Capturas de tela", "Favoritas"],
  },
  {
    packageName: "com.android.settings",
    label: "Configurações",
    category: "system",
    iconKey: "settings",
    accentHex: "#94A3B8",
    notifications: 0,
    aliases: ["ajustes", "sistema", "wifi", "bluetooth"],
    dynamicShortcuts: ["Rede e Internet", "Bateria", "Tela"],
  },
  {
    packageName: "com.itsaky.androidide",
    label: "AndroidIDE",
    category: "utilities",
    iconKey: "terminal",
    accentHex: "#22D3EE",
    notifications: 0,
    aliases: ["codigo", "kotlin", "compilar", "apk"],
    dynamicShortcuts: ["Abrir NossoUniverso", "Terminal Gradle"],
  },
  {
    packageName: "com.github.android",
    label: "GitHub",
    category: "utilities",
    iconKey: "code",
    accentHex: "#E2E8F0",
    notifications: 1,
    aliases: ["git", "repo", "hilm"],
    dynamicShortcuts: ["Repositório HILM-", "Actions"],
  },
  {
    packageName: "com.nossouniverso.notes",
    label: "Notas",
    category: "utilities",
    iconKey: "notes",
    accentHex: "#FBBF24",
    notifications: 0,
    aliases: ["anotar", "lembrete", "texto"],
    dynamicShortcuts: ["Nova nota rápida"],
  },
  {
    packageName: "com.google.android.apps.maps",
    label: "Mapas",
    category: "utilities",
    iconKey: "map",
    accentHex: "#34D399",
    notifications: 0,
    aliases: ["gps", "rota", "endereco"],
    dynamicShortcuts: ["Ir para casa", "Trabalho"],
  },
  {
    packageName: "com.google.android.gm",
    label: "Gmail",
    category: "finance",
    iconKey: "mail",
    accentHex: "#F87171",
    notifications: 4,
    aliases: ["email", "correio"],
    dynamicShortcuts: ["Escrever e-mail"],
  },
  {
    packageName: "com.google.android.calendar",
    label: "Agenda",
    category: "finance",
    iconKey: "calendar",
    accentHex: "#60A5FA",
    notifications: 0,
    aliases: ["calendario", "eventos"],
    dynamicShortcuts: ["Novo evento"],
  },
  {
    packageName: "com.google.android.apps.nbu.files",
    label: "Arquivos",
    category: "system",
    iconKey: "folder",
    accentHex: "#38BDF8",
    notifications: 0,
    aliases: ["explorer", "downloads", "zip"],
    dynamicShortcuts: ["Downloads", "Interno"],
  },
  {
    packageName: "com.google.android.calculator",
    label: "Calculadora",
    category: "utilities",
    iconKey: "calculator",
    accentHex: "#34D399",
    notifications: 0,
    aliases: ["calc", "contas"],
    dynamicShortcuts: ["Abrir científica"],
  },
  {
    packageName: "com.google.android.deskclock",
    label: "Relógio",
    category: "system",
    iconKey: "clock",
    accentHex: "#22D3EE",
    notifications: 0,
    aliases: ["alarme", "despertador", "timer", "cronometro"],
    dynamicShortcuts: ["Novo alarme", "Iniciar timer"],
  },
];

export const DEFAULT_SLOTS: Record<SlotPosition, SlotItem> = {
  DOCK_1: { position: "DOCK_1", type: "app", packageName: "com.android.dialer" },
  DOCK_2: { position: "DOCK_2", type: "app", packageName: "com.whatsapp" },
  DOCK_4: { position: "DOCK_4", type: "app", packageName: "com.android.chrome" },
  DOCK_5: { position: "DOCK_5", type: "app", packageName: "com.android.camera2" },

  TOP_1: { position: "TOP_1", type: "app", packageName: "com.nu.production" },
  TOP_2: { position: "TOP_2", type: "app", packageName: "com.spotify.music" },
  TOP_3: {
    position: "TOP_3",
    type: "folder",
    folderTitle: "Dev & Código",
    folderPackages: [
      "com.itsaky.androidide",
      "com.github.android",
      "com.google.android.apps.nbu.files",
      "com.nossouniverso.notes",
    ],
  },
  TOP_4: { position: "TOP_4", type: "app", packageName: "com.google.android.youtube" },
  TOP_5: { position: "TOP_5", type: "app", packageName: "com.android.settings" },

  LEFT_1: { position: "LEFT_1", type: "app", packageName: "com.instagram.android" },
  LEFT_2: { position: "LEFT_2", type: "app", packageName: "com.discord" },
  LEFT_3: { position: "LEFT_3", type: "app", packageName: "com.google.android.apps.messaging" },
  LEFT_4: { position: "LEFT_4", type: "app", packageName: "com.google.android.gm" },
  LEFT_5: { position: "LEFT_5", type: "empty" },

  RIGHT_1: { position: "RIGHT_1", type: "app", packageName: "com.google.android.apps.photos" },
  RIGHT_2: { position: "RIGHT_2", type: "app", packageName: "com.google.android.apps.maps" },
  RIGHT_3: { position: "RIGHT_3", type: "app", packageName: "com.google.android.calendar" },
  RIGHT_4: { position: "RIGHT_4", type: "app", packageName: "com.google.android.calculator" },
  RIGHT_5: { position: "RIGHT_5", type: "app", packageName: "com.google.android.deskclock" },
};

export const INITIAL_LAUNCHER_CONFIG: LauncherConfigState = {
  schema: "nosso_universo_layout_v2",
  themeId: "default",
  iconPack: "hilm-artifacts",
  hudOpacity: 78,
  hudGlow: 70,
  customColorsEnabled: false,
  primaryHex: "#22D3EE",
  secondaryHex: "#F59E0B",
  transitionEffect: "portal",
  transitionDurationMs: 360,
  keyboardStyle: "auto",
  keyboardShape: "auto",
  showClockWidget: true,
  showBatteryWidget: true,
  showMediaWidget: true,
  slots: DEFAULT_SLOTS,
  hiddenPackages: [],
  customAliases: {},
};

export const TRANSITION_EFFECTS: Array<{
  id: TransitionEffectId;
  name: string;
  description: string;
}> = [
  { id: "portal", name: "Portal Holográfico", description: "Expansão concêntrica a partir do ícone tocado" },
  { id: "disintegration", name: "Desintegração Digital", description: "Micropartículas pontuais dispersas em feixe" },
  { id: "light_scan", name: "Varredura de Luz", description: "Feixe direcional de varredura tática" },
  { id: "dimensional_slide", name: "Deslizamento Dimensional", description: "Transição espacial em profundidade" },
  { id: "energy_dissolve", name: "Dissolução Energética", description: "Pulso luminoso com suavização HUD" },
  { id: "classic", name: "Transição Clássica", description: "Resposta rápida e minimalista" },
];

export const KEYBOARD_STYLES: Array<{
  id: KeyboardStyleId;
  name: string;
  bgClass: string;
  keyClass: string;
  accentHex: string;
}> = [
  {
    id: "auto",
    name: "Automático (Segue Tema)",
    bgClass: "bg-[#070D19]/95 border-cyan-500/35",
    keyClass: "bg-[#111C30] text-slate-100 border-cyan-400/25",
    accentHex: "#22D3EE",
  },
  {
    id: "hilm_classic",
    name: "HILM Clássico",
    bgClass: "bg-[#060C18]/95 border-cyan-400/40",
    keyClass: "bg-[#0E1A2F] text-cyan-50 border-cyan-400/30",
    accentHex: "#22D3EE",
  },
  {
    id: "luna_holo",
    name: "Luna Holográfico",
    bgClass: "bg-[#06101F]/95 border-cyan-300/45",
    keyClass: "bg-[#0A1E36]/90 text-cyan-100 border-cyan-300/35",
    accentHex: "#00E5FF",
  },
  {
    id: "maya_ceramic",
    name: "Maya Cerâmica",
    bgClass: "bg-[#120F0A]/95 border-amber-400/40",
    keyClass: "bg-[#221A10] text-amber-50 border-amber-400/30",
    accentHex: "#F59E0B",
  },
  {
    id: "iris_lumen",
    name: "Íris Lumen (Vidro & Cobre)",
    bgClass: "bg-[#110D14]/95 border-orange-400/40",
    keyClass: "bg-[#1D1620] text-orange-50 border-orange-300/30",
    accentHex: "#FB923C",
  },
  {
    id: "obsidian_stealth",
    name: "Obsidiana Stealth (OLED)",
    bgClass: "bg-black border-neutral-800",
    keyClass: "bg-[#0A0A0C] text-slate-200 border-neutral-800",
    accentHex: "#94A3B8",
  },
  {
    id: "tron_vector",
    name: "HUD Vetorial / Tron",
    bgClass: "bg-[#020A10] border-cyan-400/70",
    keyClass: "bg-[#041824] text-cyan-200 border-cyan-400/60",
    accentHex: "#38BDF8",
  },
  {
    id: "titanium_liquid",
    name: "Titânio Líquido",
    bgClass: "bg-[#141923] border-slate-400/35",
    keyClass: "bg-gradient-to-b from-slate-700 to-slate-800 text-white border-slate-400/35",
    accentHex: "#CBD5E1",
  },
  {
    id: "crt_retro",
    name: "Terminal Retrô (CRT)",
    bgClass: "bg-[#031206] border-emerald-500/55",
    keyClass: "bg-[#06210C] text-emerald-300 border-emerald-500/45 font-mono",
    accentHex: "#22C55E",
  },
  {
    id: "hex_honeycomb",
    name: "Colmeia Hexagonal",
    bgClass: "bg-[#141006] border-amber-500/45",
    keyClass: "bg-[#241B0A] text-amber-200 border-amber-400/40",
    accentHex: "#FBBF24",
  },
  {
    id: "pixel_8bit",
    name: "Pixel 8-Bits",
    bgClass: "bg-[#131126] border-fuchsia-400/50",
    keyClass: "bg-[#211D40] text-fuchsia-100 border-fuchsia-400/45 font-mono",
    accentHex: "#E879F9",
  },
];

export const KEYBOARD_SHAPES: Array<{ id: KeyboardKeyShape; label: string; radiusClass: string }> = [
  { id: "auto", label: "Automático", radiusClass: "rounded-md" },
  { id: "rounded", label: "Arredondada", radiusClass: "rounded-lg" },
  { id: "chamfer", label: "Chanfrada", radiusClass: "rounded-sm" },
  { id: "pill", label: "Pílula", radiusClass: "rounded-full" },
  { id: "square", label: "Quadrada", radiusClass: "rounded-none" },
  { id: "underline", label: "Sublinhada", radiusClass: "rounded-none border-t-0 border-x-0 border-b-2" },
  { id: "hex", label: "Hexágono", radiusClass: "rounded-md" },
  { id: "pixel", label: "Pixel", radiusClass: "rounded-none" },
];

export const QUICK_ACTIONS: Array<{
  id: string;
  title: string;
  subtitle: string;
  keywords: string[];
}> = [
  { id: "wifi", title: "Alternar Wi-Fi", subtitle: "Ação rápida do sistema", keywords: ["wifi", "rede", "internet"] },
  { id: "bluetooth", title: "Bluetooth", subtitle: "Configurações rápidas", keywords: ["bluetooth", "bt", "fone"] },
  { id: "lantern", title: "Lanterna Traseira", subtitle: "Camera2 Torch Toggle", keywords: ["lanterna", "luz", "flash"] },
  { id: "lock", title: "Bloquear Tela", subtitle: "Acessibilidade sem root", keywords: ["bloquear", "tela", "lock"] },
  { id: "notifications", title: "Expandir Notificações", subtitle: "Painel superior Android", keywords: ["notificacoes", "avisos"] },
  { id: "battery", title: "Uso de Bateria", subtitle: "Consumo e temperatura", keywords: ["bateria", "energia"] },
  { id: "brightness", title: "Brilho & Tela", subtitle: "Ajuste de exibição", keywords: ["tela", "brilho", "som"] },
  { id: "edit_mode", title: "Modo de Edição HUD", subtitle: "Reorganizar os 19 slots", keywords: ["editar", "slots", "atalhos"] },
];

function normalizeText(value: string): string {
  return value
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .trim();
}

function tryEvaluateMath(rawQuery: string): string | null {
  const trimmed = rawQuery.trim();
  if (!trimmed) return null;

  const percentOfMatch = trimmed.match(/^(\d+(?:[.,]\d+)?)\s*%\s*(?:de|\*)\s*(\d+(?:[.,]\d+)?)$/i);
  if (percentOfMatch) {
    const pct = parseFloat(percentOfMatch[1].replace(",", "."));
    const base = parseFloat(percentOfMatch[2].replace(",", "."));
    const result = (pct / 100) * base;
    if (Number.isFinite(result)) {
      return result.toLocaleString("pt-BR", { maximumFractionDigits: 4 });
    }
  }

  const normalizedExpr = trimmed
    .replace(/,/g, ".")
    .replace(/×/g, "*")
    .replace(/÷/g, "/");

  if (!/^[0-9+\-*/().\s]+$/.test(normalizedExpr)) return null;
  if (!/[+\-*/]/.test(normalizedExpr)) return null;

  try {
    const fn = new Function(`"use strict"; return (${normalizedExpr});`) as () => unknown;
    const val = fn();
    if (typeof val === "number" && Number.isFinite(val)) {
      return val.toLocaleString("pt-BR", { maximumFractionDigits: 4 });
    }
  } catch {
    return null;
  }
  return null;
}

export function evaluateCommandHud(
  rawQuery: string,
  apps: InstalledAppItem[],
  customAliases: Record<string, string[]>,
  hiddenPackages: string[],
): CommandHudResult[] {
  const q = normalizeText(rawQuery);
  const results: CommandHudResult[] = [];
  if (!q) return results;

  const mathResult = tryEvaluateMath(rawQuery);
  if (mathResult) {
    results.push({
      id: "math-result",
      kind: "math",
      title: `= ${mathResult}`,
      subtitle: "Calculadora HILM offline · Toque para copiar",
      badge: "CÁLCULO",
      copyValue: mathResult,
    });
  }

  const timerMatch = q.match(/^(?:timer|temporizador)\s+(\d+)\s*(s|m|h)?$/);
  if (timerMatch) {
    const unit = timerMatch[2] === "s" ? "segundos" : timerMatch[2] === "h" ? "horas" : "minutos";
    results.push({
      id: "cmd-timer",
      kind: "command",
      title: `Iniciar timer de ${timerMatch[1]} ${unit}`,
      subtitle: "Comando dinâmico PT-BR -> Relógio do Sistema",
      badge: "TIMER",
    });
  }

  const alarmMatch = q.match(/^(?:alarme|despertador)\s+(\d{1,2})[:h](\d{2})?$/);
  if (alarmMatch) {
    const hh = alarmMatch[1].padStart(2, "0");
    const mm = (alarmMatch[2] ?? "00").padStart(2, "0");
    results.push({
      id: "cmd-alarm",
      kind: "command",
      title: `Programar alarme para ${hh}:${mm}`,
      subtitle: "Comando dinâmico PT-BR -> Despertador",
      badge: "ALARME",
    });
  }

  const callMatch = q.match(/^(?:ligar|tel)\s+(.+)$/);
  if (callMatch) {
    results.push({
      id: "cmd-call",
      kind: "command",
      title: `Discar para ${callMatch[1]}`,
      subtitle: "Abre o discador nativo preenchido",
      badge: "LIGAR",
    });
  }

  const webMatch = rawQuery.trim().match(/^(?:web|google|buscar|pesquisar|\?)\s+(.+)$/i);
  if (webMatch) {
    results.push({
      id: "cmd-web",
      kind: "command",
      title: `Pesquisar "${webMatch[1]}" na web`,
      subtitle: "Abre pesquisa rápida no navegador padrão",
      badge: "WEB",
    });
  }

  for (const qa of QUICK_ACTIONS) {
    const matchesQa =
      normalizeText(qa.title).includes(q) ||
      qa.keywords.some((kw) => kw.includes(q) || q.includes(kw));
    if (matchesQa) {
      results.push({
        id: `qa-${qa.id}`,
        kind: "quick_action",
        title: qa.title,
        subtitle: qa.subtitle,
        badge: "AÇÃO",
      });
    }
  }

  const scoredApps = apps
    .filter((a) => !hiddenPackages.includes(a.packageName))
    .map((app) => {
      const label = normalizeText(app.label);
      const pkg = normalizeText(app.packageName);
      const allAliases = [
        ...app.aliases,
        ...(customAliases[app.packageName] ?? []),
      ].map(normalizeText);
      const initials = label
        .split(/\s+/)
        .map((w) => w[0] ?? "")
        .join("");

      let score = 0;
      if (label === q) score += 120;
      else if (label.startsWith(q)) score += 95;
      else if (allAliases.some((a) => a === q)) score += 90;
      else if (allAliases.some((a) => a.startsWith(q))) score += 75;
      else if (initials.startsWith(q) && q.length >= 2) score += 65;
      else if (label.includes(q) || allAliases.some((a) => a.includes(q))) score += 55;
      else if (pkg.includes(q)) score += 35;

      return { app, score };
    })
    .filter((item) => item.score > 0)
    .sort((a, b) => b.score - a.score);

  for (const item of scoredApps.slice(0, 8)) {
    results.push({
      id: `app-${item.app.packageName}`,
      kind: "app",
      title: item.app.label,
      subtitle: item.app.packageName,
      badge: "APP",
      app: item.app,
    });
  }

  return results;
}
