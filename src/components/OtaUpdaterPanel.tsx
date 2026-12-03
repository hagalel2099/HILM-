import { useState } from "react";
import { CheckCircle2, Download, RefreshCw, ServerCrash } from "lucide-react";
import type { OtaUpdateResponse } from "../types/launcher";

export function OtaUpdaterPanel() {
  const [currentVersion, setCurrentVersion] = useState("1.0.1");
  const [loading, setLoading] = useState(false);
  const [result, setResult] = useState<OtaUpdateResponse | null>(null);

  const checkUpdates = async () => {
    setLoading(true);
    try {
      const res = await fetch(
        `/api/launcher/updates/check?currentVersion=${encodeURIComponent(currentVersion)}`,
      );
      const data = (await res.json()) as OtaUpdateResponse;
      setResult(data);
    } catch {
      setResult({
        status: "error",
        error: "Não foi possível consultar o servidor local de atualizações.",
      });
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="max-w-3xl space-y-4">
      <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-5 space-y-4">
        <div>
          <h2 className="text-base font-display font-semibold text-white">
            Atualizador OTA Privado (Cloudflare Worker)
          </h2>
          <p className="text-xs text-slate-400 mt-1">
            Consulta releases do repositório privado <span className="font-mono text-slate-200">hagalel2099/HILM-</span>{" "}
            através do proxy em <span className="font-mono text-slate-200">cloudflare-launcher-updater/</span> sem expor tokens no APK.
          </p>
        </div>

        <div className="flex flex-wrap items-end gap-3">
          <label className="space-y-1">
            <span className="block text-xs text-slate-300">Versão Atual Simulada</span>
            <input
              type="text"
              value={currentVersion}
              onChange={(e) => setCurrentVersion(e.target.value)}
              className="w-40 rounded-lg border border-slate-700 bg-[#070B14] px-3 py-2 font-mono text-xs text-white focus:border-cyan-400 focus:outline-none"
            />
          </label>

          <button
            type="button"
            onClick={checkUpdates}
            disabled={loading}
            className="px-4 py-2 rounded-lg bg-cyan-500 text-slate-950 font-semibold text-xs flex items-center gap-2 hover:bg-cyan-400 disabled:opacity-60 cursor-pointer"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? "animate-spin" : ""}`} />
            {loading ? "Consultando Worker..." : "Verificar Atualizações"}
          </button>
        </div>
      </section>

      {result && (
        <section className="rounded-xl border border-slate-800 bg-[#0B111E] p-5 space-y-3">
          {result.status === "error" || result.error ? (
            <div className="flex items-start gap-3">
              <ServerCrash className="w-5 h-5 text-amber-400 shrink-0 mt-0.5" />
              <div className="space-y-1 text-xs">
                <div className="font-semibold text-amber-200">
                  {result.errorCode === "CLOUDFLARE_WORKER_NOT_CONFIGURED"
                    ? "Worker OTA não configurado neste ambiente"
                    : "Falha na consulta OTA"}
                </div>
                <p className="text-slate-300 leading-relaxed">{result.error}</p>
                {result.errorCode === "CLOUDFLARE_WORKER_NOT_CONFIGURED" && (
                  <p className="text-slate-400 font-mono text-[11px] pt-1">
                    Defina NOSSO_UNIVERSO_UPDATE_URL e NOSSO_UNIVERSO_UPDATE_SECRET no ambiente do servidor para testar releases reais.
                  </p>
                )}
              </div>
            </div>
          ) : (
            <div className="space-y-3 text-xs">
              <div className="flex items-center justify-between gap-3">
                <div className="flex items-center gap-2">
                  <CheckCircle2 className="w-4 h-4 text-emerald-400" />
                  <span className="font-semibold text-white">
                    {result.status === "update_available"
                      ? `Nova versão disponível: v${result.latestVersion}`
                      : result.status === "up_to_date"
                        ? `Launcher atualizado (v${result.latestVersion ?? currentVersion})`
                        : "Release encontrada sem anexo APK"}
                  </span>
                </div>
                {result.assetId && result.status === "update_available" && (
                  <a
                    href={`/api/launcher/updates/download?assetId=${result.assetId}`}
                    className="px-3 py-1.5 rounded-lg bg-emerald-500 text-slate-950 font-semibold flex items-center gap-1.5 hover:bg-emerald-400"
                  >
                    <Download className="w-3.5 h-3.5" />
                    Baixar APK
                  </a>
                )}
              </div>

              <div className="grid grid-cols-2 sm:grid-cols-3 gap-2 font-mono tabular-nums text-[11px]">
                <div className="rounded-lg bg-[#070B14] border border-slate-800 p-2.5">
                  <div className="text-slate-500">VERSÃO ATUAL</div>
                  <div className="text-slate-200 mt-0.5">{result.currentVersion ?? currentVersion}</div>
                </div>
                <div className="rounded-lg bg-[#070B14] border border-slate-800 p-2.5">
                  <div className="text-slate-500">ÚLTIMA RELEASE</div>
                  <div className="text-cyan-300 mt-0.5">{result.latestVersion ?? "—"}</div>
                </div>
                <div className="rounded-lg bg-[#070B14] border border-slate-800 p-2.5">
                  <div className="text-slate-500">ARQUIVO APK</div>
                  <div className="text-slate-200 mt-0.5 truncate">{result.assetName ?? "—"}</div>
                </div>
              </div>

              {result.releaseNotes && (
                <pre className="rounded-lg bg-[#070B14] border border-slate-800 p-3 text-[11px] text-slate-300 whitespace-pre-wrap font-mono">
                  {result.releaseNotes}
                </pre>
              )}
            </div>
          )}
        </section>
      )}
    </div>
  );
}
