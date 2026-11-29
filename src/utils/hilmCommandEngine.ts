import type { InstalledAppItem } from "../types/launcher";

export type HilmCommandActionId =
  | "cmd_wifi"
  | "cmd_bluetooth"
  | "cmd_display"
  | "cmd_sound"
  | "cmd_battery"
  | "cmd_settings"
  | "cmd_themes"
  | "cmd_keyboard"
  | "cmd_icons"
  | "cmd_edit";

export interface HilmCalcResult {
  kind: "calc";
  id: "calc_result";
  expression: string;
  formattedResult: string;
  copyValue: string;
  score: number;
}

export interface HilmQuickAction {
  kind: "action";
  id: HilmCommandActionId;
  title: string;
  subtitle: string;
  badge: string;
  score: number;
}

export interface HilmAppMatch {
  kind: "app";
  id: string;
  app: InstalledAppItem;
  matchedHint?: string;
  isLearnedMatch: boolean;
  score: number;
}

export type HilmCommandCandidate = HilmCalcResult | HilmQuickAction | HilmAppMatch;

export interface HilmKeyboardChipTarget {
  id: string;
  kind: "calc" | "action" | "app";
  chipLabel: string;
}

export interface HilmCommandEvaluation {
  query: string;
  calcResult: HilmCalcResult | null;
  quickActions: HilmQuickAction[];
  appMatches: HilmAppMatch[];
  rankedApps: InstalledAppItem[];
  lockedTarget: HilmCommandCandidate | null;
  topKeyboardTargets: HilmKeyboardChipTarget[];
}

const ALIASES_STORAGE_KEY = "hilm_cmd_aliases_v1";
const TYPO_MAP_STORAGE_KEY = "hilm_cmd_typos_v1";
const TIME_LAUNCH_STORAGE_KEY = "hilm_cmd_time_v1";

interface ActionSpec {
  id: HilmCommandActionId;
  title: string;
  subtitle: string;
  badge: string;
  keywords: string[];
}

const ACTION_SPECS: ActionSpec[] = [
  {
    id: "cmd_wifi",
    title: "Configurar Wi-Fi",
    subtitle: "Abrir redes sem fio e internet",
    badge: "SISTEMA",
    keywords: ["wifi", "wi-fi", "internet", "rede", "wlan"],
  },
  {
    id: "cmd_bluetooth",
    title: "Bluetooth",
    subtitle: "Parear fones, caixas e dispositivos",
    badge: "SISTEMA",
    keywords: ["bluetooth", "bt", "fone", "parear"],
  },
  {
    id: "cmd_display",
    title: "Tela e Brilho",
    subtitle: "Ajustar brilho e tempo de tela",
    badge: "SISTEMA",
    keywords: ["brilho", "tela", "display", "luz"],
  },
  {
    id: "cmd_sound",
    title: "Som e Vibração",
    subtitle: "Volumes de mídia, toque e alertas",
    badge: "SISTEMA",
    keywords: ["som", "volume", "mudo", "vibracao", "toque"],
  },
  {
    id: "cmd_battery",
    title: "Energia e Bateria",
    subtitle: "Consumo e economia de bateria",
    badge: "SISTEMA",
    keywords: ["bateria", "energia", "carga", "economia"],
  },
  {
    id: "cmd_settings",
    title: "Configurações HILM",
    subtitle: "Abrir painel de personalização",
    badge: "HILM",
    keywords: ["config", "configuracoes", "ajustes", "settings", "hilm"],
  },
  {
    id: "cmd_themes",
    title: "Temas e Visual",
    subtitle: "Padrão HUD, Luna ou Maya",
    badge: "HILM",
    keywords: ["tema", "temas", "luna", "maya", "visual", "estilo"],
  },
  {
    id: "cmd_keyboard",
    title: "Teclado HILM",
    subtitle: "Estilos, formas 3D e efeitos táteis",
    badge: "HILM",
    keywords: ["teclado", "ime", "digitar", "teclas"],
  },
  {
    id: "cmd_icons",
    title: "Pacotes de Ícones",
    subtitle: "Trocar estilo dos ícones da tela inicial",
    badge: "HILM",
    keywords: ["icones", "icone", "pacote", "pack", "zip"],
  },
  {
    id: "cmd_edit",
    title: "Reorganizar Tela Inicial",
    subtitle: "Ativar modo de edição dos 19 atalhos",
    badge: "AÇÃO",
    keywords: ["editar", "organizar", "atalhos", "mover", "reorganizar"],
  },
];

const BUILT_IN_APP_HINTS: Array<{ triggers: string[]; tokens: string[] }> = [
  { triggers: ["zap", "zapp", "wpp", "whats", "mensagem"], tokens: ["whatsapp"] },
  {
    triggers: ["banco", "pix", "conta", "cartao", "grana"],
    tokens: ["bank", "nubank", "inter", "itau", "wallet", "finance"],
  },
  { triggers: ["cam", "foto", "selfie", "video"], tokens: ["camera"] },
  { triggers: ["galeria", "fotos", "imagens"], tokens: ["photos", "gallery", "fotos"] },
  { triggers: ["nav", "web", "navegador", "site"], tokens: ["chrome", "browser", "firefox", "brave"] },
  { triggers: ["musica", "som", "tocar"], tokens: ["spotify", "music", "deezer"] },
  { triggers: ["mapa", "gps", "rota"], tokens: ["maps", "waze", "uber"] },
  { triggers: ["nota", "anotar", "texto"], tokens: ["notes", "keep", "notas"] },
  { triggers: ["relogio", "alarme", "despertador", "timer"], tokens: ["clock", "relogio"] },
  { triggers: ["tel", "ligar", "chamada", "discador"], tokens: ["dialer", "phone", "telefone"] },
  { triggers: ["email", "correio", "mail"], tokens: ["gmail", "mail", "outlook"] },
  { triggers: ["loja", "baixar", "play"], tokens: ["vending", "store", "play"] },
  { triggers: ["calc"], tokens: ["calculator", "calculadora"] },
  { triggers: ["arq", "arquivos", "pasta"], tokens: ["files", "arquivos"] },
];

export function normalizeCommandText(input: string): string {
  return input
    .trim()
    .toLowerCase()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/\s+/g, " ");
}

export function getCurrentTimeBucket(date = new Date()): "madrugada" | "manha" | "tarde" | "noite" {
  const hour = date.getHours();
  if (hour < 6) return "madrugada";
  if (hour < 12) return "manha";
  if (hour < 18) return "tarde";
  return "noite";
}

export function loadAppAliases(): Record<string, string[]> {
  try {
    const raw = window.localStorage.getItem(ALIASES_STORAGE_KEY);
    if (!raw) return {};
    const parsed = JSON.parse(raw) as Record<string, unknown>;
    const out: Record<string, string[]> = {};
    for (const [pkg, list] of Object.entries(parsed)) {
      if (Array.isArray(list)) {
        out[pkg] = list.filter((x): x is string => typeof x === "string" && x.trim().length > 0);
      }
    }
    return out;
  } catch {
    return {};
  }
}

export function saveAliasesForPackage(
  packageName: string,
  rawCsv: string
): Record<string, string[]> {
  const current = loadAppAliases();
  const clean = Array.from(
    new Set(
      rawCsv
        .split(/[,;\n]/)
        .map((s) => s.trim())
        .filter((s) => s.length > 0)
    )
  ).slice(0, 8);
  if (clean.length === 0) {
    delete current[packageName];
  } else {
    current[packageName] = clean;
  }
  try {
    window.localStorage.setItem(ALIASES_STORAGE_KEY, JSON.stringify(current));
  } catch {
    // ignore storage quota
  }
  return current;
}

export function loadLearnedTypos(): Record<string, string> {
  try {
    const raw = window.localStorage.getItem(TYPO_MAP_STORAGE_KEY);
    if (!raw) return {};
    return JSON.parse(raw) as Record<string, string>;
  } catch {
    return {};
  }
}

export function recordSearchSelection(query: string, packageName: string): Record<string, string> {
  const norm = normalizeCommandText(query);
  const current = loadLearnedTypos();
  if (norm.length < 2) return current;
  current[norm] = packageName;
  const entries = Object.entries(current);
  const trimmed =
    entries.length > 60 ? Object.fromEntries(entries.slice(entries.length - 60)) : current;
  try {
    window.localStorage.setItem(TYPO_MAP_STORAGE_KEY, JSON.stringify(trimmed));
  } catch {
    // ignore
  }
  return trimmed;
}

export function loadTimeLaunchScores(): Record<string, number> {
  try {
    const raw = window.localStorage.getItem(TIME_LAUNCH_STORAGE_KEY);
    if (!raw) return {};
    return JSON.parse(raw) as Record<string, number>;
  } catch {
    return {};
  }
}

export function recordTimeLaunch(packageName: string): Record<string, number> {
  const current = loadTimeLaunchScores();
  const key = `${getCurrentTimeBucket()}|${packageName}`;
  current[key] = (current[key] ?? 0) + 1;
  try {
    window.localStorage.setItem(TIME_LAUNCH_STORAGE_KEY, JSON.stringify(current));
  } catch {
    // ignore
  }
  return current;
}

export function tryEvaluateMath(rawInput: string): HilmCalcResult | null {
  const trimmed = rawInput.trim();
  if (!trimmed) return null;

  const pctOfMatch = trimmed.match(
    /^([+-]?\d+(?:[.,]\d+)?)\s*%\s*de\s*([+-]?\d+(?:[.,]\d+)?)$/i
  );
  if (pctOfMatch) {
    const pct = Number.parseFloat(pctOfMatch[1].replace(",", "."));
    const base = Number.parseFloat(pctOfMatch[2].replace(",", "."));
    if (!Number.isFinite(pct) || !Number.isFinite(base)) return null;
    const val = (pct / 100) * base;
    if (!Number.isFinite(val)) return null;
    const formatted = formatCalcNumber(val);
    return {
      kind: "calc",
      id: "calc_result",
      expression: trimmed,
      formattedResult: formatted,
      copyValue: formatted,
      score: 1200,
    };
  }

  const normalizedExpr = trimmed
    .replace(/[×xX]/g, "*")
    .replace(/÷/g, "/")
    .replace(/,/g, ".");

  if (!/[+\-*/%]/.test(normalizedExpr)) return null;
  if (!/^[0-9+\-*/().%\s]+$/.test(normalizedExpr)) return null;

  const parsed = evaluateExpressionSafe(normalizedExpr);
  if (parsed === null || !Number.isFinite(parsed)) return null;

  const formatted = formatCalcNumber(parsed);
  return {
    kind: "calc",
    id: "calc_result",
    expression: trimmed,
    formattedResult: formatted,
    copyValue: formatted,
    score: 1200,
  };
}

function formatCalcNumber(value: number): string {
  if (Math.abs(value - Math.round(value)) < 1e-9) {
    return String(Math.round(value));
  }
  const rounded = Number(value.toFixed(6));
  return String(rounded).replace(".", ",");
}

function evaluateExpressionSafe(src: string): number | null {
  let pos = 0;

  const skipSpaces = () => {
    while (pos < src.length && src[pos] === " ") pos++;
  };

  const parseExpression = (): number => {
    let left = parseTerm();
    while (true) {
      skipSpaces();
      if (pos >= src.length) break;
      const ch = src[pos];
      if (ch === "+") {
        pos++;
        left += parseTerm();
      } else if (ch === "-") {
        pos++;
        left -= parseTerm();
      } else {
        break;
      }
    }
    return left;
  };

  const parseTerm = (): number => {
    let left = parseFactor();
    while (true) {
      skipSpaces();
      if (pos >= src.length) break;
      const ch = src[pos];
      if (ch === "*") {
        pos++;
        left *= parseFactor();
      } else if (ch === "/") {
        pos++;
        const divisor = parseFactor();
        if (Math.abs(divisor) < 1e-12) throw new Error("Division by zero");
        left /= divisor;
      } else {
        break;
      }
    }
    return left;
  };

  const parseFactor = (): number => {
    skipSpaces();
    if (pos >= src.length) throw new Error("Unexpected end");

    let value: number;
    const ch = src[pos];
    if (ch === "+") {
      pos++;
      value = parseFactor();
    } else if (ch === "-") {
      pos++;
      value = -parseFactor();
    } else if (ch === "(") {
      pos++;
      value = parseExpression();
      skipSpaces();
      if (pos >= src.length || src[pos] !== ")") throw new Error("Unclosed");
      pos++;
    } else {
      const start = pos;
      let dots = 0;
      while (pos < src.length && ((src[pos] >= "0" && src[pos] <= "9") || src[pos] === ".")) {
        if (src[pos] === ".") dots++;
        pos++;
      }
      if (pos === start || dots > 1) throw new Error("Bad number");
      value = Number.parseFloat(src.slice(start, pos));
    }

    skipSpaces();
    if (pos < src.length && src[pos] === "%") {
      pos++;
      value /= 100;
    }
    return value;
  };

  try {
    const val = parseExpression();
    skipSpaces();
    return pos === src.length && Number.isFinite(val) ? val : null;
  } catch {
    return null;
  }
}

function damerauLevenshtein(a: string, b: string): number {
  if (a === b) return 0;
  if (!a.length) return b.length;
  if (!b.length) return a.length;
  if (Math.abs(a.length - b.length) > 3) return 4;

  const dp: number[][] = Array.from({ length: a.length + 1 }, () =>
    new Array<number>(b.length + 1).fill(0)
  );
  for (let i = 0; i <= a.length; i++) dp[i][0] = i;
  for (let j = 0; j <= b.length; j++) dp[0][j] = j;

  for (let i = 1; i <= a.length; i++) {
    for (let j = 1; j <= b.length; j++) {
      const cost = a[i - 1] === b[j - 1] ? 0 : 1;
      let best = Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost);
      if (i > 1 && j > 1 && a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1]) {
        best = Math.min(best, dp[i - 2][j - 2] + 1);
      }
      dp[i][j] = best;
    }
  }
  return dp[a.length][b.length];
}

export function evaluateHilmCommand(params: {
  rawQuery: string;
  apps: InstalledAppItem[];
  recentPackages: string[];
  userAliases: Record<string, string[]>;
  learnedMatches: Record<string, string>;
  timeScores: Record<string, number>;
}): HilmCommandEvaluation {
  const { rawQuery, apps, recentPackages, userAliases, learnedMatches, timeScores } = params;
  const trimmed = rawQuery.trim();
  const normalized = normalizeCommandText(trimmed);
  const timeBucket = getCurrentTimeBucket();

  if (!normalized) {
    const byPkg = new Map(apps.map((a) => [a.packageName, a]));
    const idleChips: HilmKeyboardChipTarget[] = [];
    const seen = new Set<string>();

    const scored = apps
      .map((app) => {
        const tf = timeScores[`${timeBucket}|${app.packageName}`] ?? 0;
        const rIdx = recentPackages.indexOf(app.packageName);
        const rBonus = rIdx >= 0 ? Math.max(2, 20 - rIdx * 2) : 0;
        return { app, score: tf * 12 + rBonus };
      })
      .filter((x) => x.score > 0)
      .sort((a, b) => b.score - a.score);

    for (const item of scored) {
      if (idleChips.length >= 2) break;
      if (!seen.has(item.app.packageName)) {
        seen.add(item.app.packageName);
        idleChips.push({
          id: item.app.packageName,
          kind: "app",
          chipLabel: item.app.label,
        });
      }
    }
    if (idleChips.length === 0) {
      for (const pkg of recentPackages) {
        const app = byPkg.get(pkg);
        if (app && !seen.has(pkg)) {
          seen.add(pkg);
          idleChips.push({ id: pkg, kind: "app", chipLabel: app.label });
        }
        if (idleChips.length >= 2) break;
      }
    }
    if (idleChips.length < 3) {
      idleChips.push({ id: "cmd_settings", kind: "action", chipLabel: "⚡ Config" });
    }

    return {
      query: rawQuery,
      calcResult: null,
      quickActions: [],
      appMatches: [],
      rankedApps: apps,
      lockedTarget: null,
      topKeyboardTargets: idleChips.slice(0, 3),
    };
  }

  const calcResult = tryEvaluateMath(trimmed);

  const quickActions: HilmQuickAction[] = [];
  for (const spec of ACTION_SPECS) {
    let bestScore = 0;
    for (const kw of spec.keywords) {
      if (kw === normalized) {
        bestScore = Math.max(bestScore, 960);
      } else if (kw.startsWith(normalized) && normalized.length >= 2) {
        bestScore = Math.max(bestScore, 820 - (kw.length - normalized.length) * 6);
      } else if (normalized.length >= 3 && kw.includes(normalized)) {
        bestScore = Math.max(bestScore, 700);
      } else if (normalized.length >= 4 && damerauLevenshtein(normalized, kw) <= 1) {
        bestScore = Math.max(bestScore, 640);
      }
    }
    if (bestScore > 0) {
      quickActions.push({
        kind: "action",
        id: spec.id,
        title: spec.title,
        subtitle: spec.subtitle,
        badge: spec.badge,
        score: bestScore,
      });
    }
  }
  quickActions.sort((a, b) => b.score - a.score);
  const topActions = quickActions.slice(0, 3);

  const learnedPkg = learnedMatches[normalized];
  const appMatches: HilmAppMatch[] = [];

  for (const app of apps) {
    const labelNorm = normalizeCommandText(app.label);
    const pkgNorm = app.packageName.toLowerCase();
    const words = labelNorm.split(" ").filter(Boolean);
    const acronym = words.length >= 2 ? words.map((w) => w[0]).join("") : "";

    let baseScore = 0;
    let matchedHint: string | undefined;
    let isLearnedMatch = false;

    if (learnedPkg === app.packageName) {
      baseScore = Math.max(baseScore, 950);
      matchedHint = "Aprendido";
      isLearnedMatch = true;
    }

    const customAliases = userAliases[app.packageName] ?? [];
    for (const alias of customAliases) {
      const aliasNorm = normalizeCommandText(alias);
      if (!aliasNorm) continue;
      if (aliasNorm === normalized) {
        baseScore = Math.max(baseScore, 980);
        matchedHint = `#${alias}`;
      } else if (aliasNorm.startsWith(normalized)) {
        baseScore = Math.max(baseScore, 860);
        if (!matchedHint) matchedHint = `#${alias}`;
      } else if (aliasNorm.includes(normalized)) {
        baseScore = Math.max(baseScore, 740);
        if (!matchedHint) matchedHint = `#${alias}`;
      }
    }

    for (const rule of BUILT_IN_APP_HINTS) {
      const qMatch = rule.triggers.some(
        (t) => t === normalized || (normalized.length >= 2 && t.startsWith(normalized))
      );
      if (
        qMatch &&
        rule.tokens.some((tok) => pkgNorm.includes(tok) || labelNorm.includes(tok))
      ) {
        const triggerScore = rule.triggers.includes(normalized) ? 840 : 720;
        if (triggerScore > baseScore) {
          baseScore = triggerScore;
          if (!matchedHint) matchedHint = "Atalho";
        }
      }
    }

    if (labelNorm === normalized) {
      baseScore = Math.max(baseScore, 1000);
    } else if (labelNorm.startsWith(normalized)) {
      baseScore = Math.max(baseScore, 900 - Math.min(40, labelNorm.length));
    } else if (words.some((w) => w.startsWith(normalized))) {
      baseScore = Math.max(baseScore, 830);
    } else if (acronym && acronym.startsWith(normalized)) {
      baseScore = Math.max(baseScore, 790);
      if (!matchedHint) matchedHint = acronym.toUpperCase();
    } else if (labelNorm.includes(normalized)) {
      baseScore = Math.max(baseScore, 730);
    } else if (normalized.length >= 3 && pkgNorm.includes(normalized)) {
      baseScore = Math.max(baseScore, 620);
    } else if (normalized.length >= 3) {
      const maxDist = normalized.length >= 6 ? 2 : 1;
      const labelDist = damerauLevenshtein(
        normalized,
        labelNorm.slice(0, normalized.length + 2)
      );
      const wordDist = words.reduce((best, w) => {
        const d = damerauLevenshtein(normalized, w.slice(0, normalized.length + 2));
        return Math.min(best, d);
      }, 99);
      const bestDist = Math.min(labelDist, wordDist);
      if (bestDist <= maxDist) {
        baseScore = Math.max(baseScore, bestDist === 1 ? 660 : 560);
        if (!matchedHint) matchedHint = "Aprox.";
      }
    }

    if (baseScore > 0) {
      const rIdx = recentPackages.indexOf(app.packageName);
      const rBonus = rIdx >= 0 ? Math.max(4, 28 - rIdx * 3) : 0;
      const timeFreq = timeScores[`${timeBucket}|${app.packageName}`] ?? 0;
      const tBonus = Math.min(40, timeFreq * 8);
      appMatches.push({
        kind: "app",
        id: app.packageName,
        app,
        matchedHint,
        isLearnedMatch,
        score: baseScore + rBonus + tBonus,
      });
    }
  }

  appMatches.sort((a, b) => {
    if (b.score !== a.score) return b.score - a.score;
    return a.app.label.localeCompare(b.app.label);
  });

  const candidates: HilmCommandCandidate[] = [
    ...(calcResult ? [calcResult] : []),
    ...topActions,
    ...appMatches,
  ].sort((a, b) => b.score - a.score);

  const lockedTarget = candidates[0] ?? null;
  const topKeyboardTargets: HilmKeyboardChipTarget[] = candidates.slice(0, 3).map((item) => {
    if (item.kind === "calc") {
      return { id: item.id, kind: "calc", chipLabel: `= ${item.formattedResult}` };
    }
    if (item.kind === "action") {
      return { id: item.id, kind: "action", chipLabel: `⚡ ${item.title}` };
    }
    return { id: item.id, kind: "app", chipLabel: item.app.label };
  });

  return {
    query: rawQuery,
    calcResult,
    quickActions: topActions,
    appMatches,
    rankedApps: appMatches.map((m) => m.app),
    lockedTarget,
    topKeyboardTargets,
  };
}
