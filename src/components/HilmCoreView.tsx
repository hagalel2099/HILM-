import type { LauncherThemeId } from "../types/launcher";

interface HilmCoreViewProps {
  themeId: LauncherThemeId;
  primaryHex: string;
  secondaryHex: string;
  glowPercent: number;
  totalNotifications: number;
  batteryPercent: number;
  onTap: () => void;
  onDoubleTap: () => void;
}

export function HilmCoreView({
  themeId,
  primaryHex,
  secondaryHex,
  glowPercent,
  totalNotifications,
  batteryPercent,
  onTap,
  onDoubleTap,
}: HilmCoreViewProps) {
  const glowAlpha = Math.max(0.15, Math.min(0.9, glowPercent / 100));

  if (themeId === "luna") {
    return (
      <button
        type="button"
        onClick={onTap}
        onDoubleClick={onDoubleTap}
        title="Botão Orbital Luna · Toque: OTA · Duplo toque: Telemetria"
        className="group relative w-14 h-14 rounded-full flex items-center justify-center border transition-transform active:scale-95 cursor-pointer"
        style={{
          borderColor: `${primaryHex}88`,
          backgroundColor: "rgba(5, 11, 22, 0.78)",
          boxShadow: `0 0 ${Math.round(18 * glowAlpha)}px ${primaryHex}55`,
        }}
      >
        <svg viewBox="0 0 64 64" className="absolute inset-0 w-full h-full animate-hilm-orbit" aria-hidden="true">
          <circle cx="32" cy="32" r="28" fill="none" stroke={primaryHex} strokeWidth="1.5" strokeDasharray="18 10 6 10" strokeOpacity="0.75" />
          <circle cx="60" cy="32" r="2.4" fill={secondaryHex} />
        </svg>
        <img
          src="/assets/hilm_central_core.png"
          alt="Núcleo Orbital Luna"
          className="w-8 h-8 object-contain rounded-full"
        />
        {totalNotifications > 0 && (
          <span
            className="absolute -top-1 -right-1 min-w-5 h-5 px-1 rounded-full text-[10px] font-mono font-bold tabular-nums flex items-center justify-center text-slate-950"
            style={{ backgroundColor: secondaryHex }}
          >
            {totalNotifications}
          </span>
        )}
      </button>
    );
  }

  return (
    <button
      type="button"
      onClick={onTap}
      onDoubleClick={onDoubleTap}
      title="Núcleo HILM · Toque: Atualização OTA · Duplo toque: Telemetria ao Vivo"
      className="group relative flex flex-col items-center justify-center cursor-pointer select-none focus:outline-none"
    >
      <div
        className="relative w-32 h-32 flex items-center justify-center rounded-full transition-transform duration-200 group-hover:scale-[1.03] group-active:scale-95"
        style={{
          boxShadow: `0 0 ${Math.round(36 * glowAlpha)}px ${primaryHex}40`,
        }}
      >
        <svg viewBox="0 0 140 140" className="absolute inset-0 w-full h-full pointer-events-none" aria-hidden="true">
          <g className="origin-center animate-hilm-orbit">
            <ellipse
              cx="70"
              cy="70"
              rx="62"
              ry="24"
              transform="rotate(-26 70 70)"
              fill="none"
              stroke={primaryHex}
              strokeWidth="1.6"
              strokeOpacity="0.82"
              strokeDasharray="110 24 16 14"
            />
            <circle cx="126" cy="44" r="3.4" fill={primaryHex} />
          </g>
          <g className="origin-center animate-hilm-orbit-slow">
            <ellipse
              cx="70"
              cy="70"
              rx="60"
              ry="24"
              transform="rotate(28 70 70)"
              fill="none"
              stroke={secondaryHex}
              strokeWidth="1.5"
              strokeOpacity="0.78"
              strokeDasharray="92 30 14 22"
            />
            <circle cx="123" cy="98" r="3.2" fill={secondaryHex} />
          </g>
          <ellipse
            cx="70"
            cy="70"
            rx="54"
            ry="20"
            transform="rotate(88 70 70)"
            fill="none"
            stroke="#A855F7"
            strokeWidth="1.2"
            strokeOpacity="0.52"
            strokeDasharray="55 24"
          />
        </svg>

        <div
          className="relative w-16 h-16 rounded-full flex items-center justify-center border bg-[#060B17]/85"
          style={{
            borderColor: `${primaryHex}99`,
            boxShadow: `inset 0 0 16px ${primaryHex}44`,
          }}
        >
          <img
            src="/assets/hilm_central_core.png"
            alt="Núcleo HILM"
            className="w-12 h-12 object-contain"
          />
        </div>
      </div>

      <div className="mt-1 flex items-center gap-2 px-2.5 py-0.5 rounded-md bg-[#060B17]/80 border border-slate-700/70 text-[10px] font-mono tabular-nums text-slate-200">
        <span style={{ color: primaryHex }}>BAT {batteryPercent}%</span>
        <span className="text-slate-600">|</span>
        <span style={{ color: secondaryHex }}>NOTIF {totalNotifications}</span>
      </div>
    </button>
  );
}
