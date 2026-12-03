import { useEffect, useMemo, useState } from "react";
import { Copy, Download, FileCode2, FolderArchive, Search } from "lucide-react";
import type {
  AndroidProjectFileContent,
  AndroidProjectTreeResponse,
} from "../types/launcher";

export function AndroidProjectExplorer() {
  const [tree, setTree] = useState<AndroidProjectTreeResponse | null>(null);
  const [loadingTree, setLoadingTree] = useState(true);
  const [treeError, setTreeError] = useState<string | null>(null);
  const [filter, setFilter] = useState("");
  const [selectedPath, setSelectedPath] = useState<string | null>(null);
  const [fileData, setFileData] = useState<AndroidProjectFileContent | null>(null);
  const [loadingFile, setLoadingFile] = useState(false);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    let active = true;
    setLoadingTree(true);
    fetch("/api/android-project/tree")
      .then(async (res) => {
        if (!res.ok) throw new Error("Falha ao listar arquivos do projeto Android");
        return (await res.json()) as AndroidProjectTreeResponse;
      })
      .then((data) => {
        if (!active) return;
        setTree(data);
        const preferred =
          data.files.find((f) => f.path.endsWith("MainActivity.kt")) ??
          data.files.find((f) => f.path.endsWith("funcoes_e_diferenciais_launcher.txt")) ??
          data.files[0];
        if (preferred) setSelectedPath(preferred.path);
      })
      .catch((err) => {
        if (!active) return;
        setTreeError(err instanceof Error ? err.message : "Erro ao carregar projeto Android");
      })
      .finally(() => {
        if (active) setLoadingTree(false);
      });

    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!selectedPath) return;
    let active = true;
    setLoadingFile(true);
    fetch(`/api/android-project/file?path=${encodeURIComponent(selectedPath)}`)
      .then(async (res) => {
        if (!res.ok) throw new Error("Falha ao abrir arquivo");
        return (await res.json()) as AndroidProjectFileContent;
      })
      .then((data) => {
        if (active) setFileData(data);
      })
      .catch(() => {
        if (active) setFileData(null);
      })
      .finally(() => {
        if (active) setLoadingFile(false);
      });

    return () => {
      active = false;
    };
  }, [selectedPath]);

  const filteredFiles = useMemo(() => {
    if (!tree) return [];
    const q = filter.trim().toLowerCase();
    if (!q) return tree.files;
    return tree.files.filter((f) => f.path.toLowerCase().includes(q));
  }, [tree, filter]);

  const formatBytes = (bytes: number) => {
    if (bytes < 1024) return `${bytes} B`;
    return `${(bytes / 1024).toFixed(1)} KB`;
  };

  const handleCopy = () => {
    if (!fileData?.content) return;
    navigator.clipboard?.writeText(fileData.content).then(() => {
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    });
  };

  return (
    <div className="space-y-4">
      {/* Top Specs Bar */}
      <div className="rounded-xl border border-slate-800 bg-[#0B111E] p-4 flex flex-wrap items-center justify-between gap-4">
        <div className="flex flex-wrap items-center gap-6 text-xs">
          <div>
            <div className="text-slate-400">Projeto Nativo</div>
            <div className="font-display font-semibold text-white">
              {tree?.projectName ?? "NossoUniversoLauncher"}
            </div>
          </div>
          <div>
            <div className="text-slate-400">Gradle / AGP</div>
            <div className="font-mono tabular-nums text-cyan-300">
              {tree ? `${tree.gradleVersion} · AGP ${tree.agpVersion}` : "8.0 · AGP 8.1.4"}
            </div>
          </div>
          <div>
            <div className="text-slate-400">SDK / JDK</div>
            <div className="font-mono tabular-nums text-slate-200">
              {tree ? `minSdk ${tree.minSdk} · compileSdk ${tree.compileSdk} · JDK ${tree.jdkVersion}` : "minSdk 23 · compileSdk 33"}
            </div>
          </div>
          <div>
            <div className="text-slate-400">Arquivos</div>
            <div className="font-mono tabular-nums text-slate-200">
              {tree ? tree.files.length : "—"}
            </div>
          </div>
        </div>

        <a
          href="/api/android-project/download-zip"
          className="px-3.5 py-2 rounded-lg bg-cyan-500 text-slate-950 font-semibold text-xs flex items-center gap-2 hover:bg-cyan-400 transition-colors whitespace-nowrap shrink-0"
        >
          <FolderArchive className="w-4 h-4" />
          Baixar ZIP AndroidIDE
        </a>
      </div>

      {treeError && (
        <div className="rounded-xl border border-red-500/40 bg-red-950/30 p-4 text-xs text-red-200">
          {treeError}
        </div>
      )}

      {/* Explorer Split */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        {/* File List */}
        <div className="lg:col-span-4 rounded-xl border border-slate-800 bg-[#0B111E] flex flex-col h-[560px]">
          <div className="p-3 border-b border-slate-800">
            <div className="flex items-center gap-2 rounded-lg border border-slate-700 bg-[#070B14] px-2.5 py-1.5">
              <Search className="w-3.5 h-3.5 text-slate-400 shrink-0" />
              <input
                type="text"
                value={filter}
                onChange={(e) => setFilter(e.target.value)}
                placeholder="Filtrar arquivos Kotlin, XML, TXT..."
                className="flex-1 bg-transparent text-xs text-slate-100 placeholder:text-slate-500 focus:outline-none"
              />
            </div>
          </div>

          <div className="flex-1 overflow-y-auto divide-y divide-slate-800/60">
            {loadingTree ? (
              <div className="p-4 space-y-2">
                {Array.from({ length: 8 }).map((_, i) => (
                  <div key={i} className="h-7 rounded bg-slate-800/60 animate-pulse" />
                ))}
              </div>
            ) : filteredFiles.length === 0 ? (
              <div className="p-6 text-center text-xs text-slate-500">
                Nenhum arquivo encontrado para &ldquo;{filter}&rdquo;.
              </div>
            ) : (
              filteredFiles.map((file) => {
                const active = selectedPath === file.path;
                return (
                  <button
                    key={file.path}
                    type="button"
                    onClick={() => setSelectedPath(file.path)}
                    className={`w-full px-3 py-2 flex items-center justify-between gap-2 text-left text-xs cursor-pointer transition-colors ${
                      active
                        ? "bg-cyan-500/15 text-cyan-200"
                        : "text-slate-300 hover:bg-slate-800/50"
                    }`}
                  >
                    <span className="truncate font-mono text-[11px]">{file.path}</span>
                    <span className="text-[10px] font-mono tabular-nums text-slate-500 shrink-0">
                      {formatBytes(file.size)}
                    </span>
                  </button>
                );
              })
            )}
          </div>
        </div>

        {/* File Viewer */}
        <div className="lg:col-span-8 rounded-xl border border-slate-800 bg-[#0B111E] flex flex-col h-[560px]">
          <div className="px-4 py-2.5 border-b border-slate-800 flex items-center justify-between gap-3">
            <div className="flex items-center gap-2 min-w-0">
              <FileCode2 className="w-4 h-4 text-cyan-400 shrink-0" />
              <span className="font-mono text-xs text-slate-200 truncate">
                {selectedPath ?? "Selecione um arquivo"}
              </span>
            </div>
            {selectedPath && (
              <div className="flex items-center gap-2 shrink-0">
                {fileData?.content && (
                  <button
                    type="button"
                    onClick={handleCopy}
                    className="px-2.5 py-1 rounded-md border border-slate-700 bg-[#070B14] text-[11px] text-slate-200 hover:border-cyan-400 flex items-center gap-1 cursor-pointer"
                  >
                    <Copy className="w-3 h-3" />
                    {copied ? "Copiado" : "Copiar"}
                  </button>
                )}
                <a
                  href={`/api/android-project/download-file?path=${encodeURIComponent(selectedPath)}`}
                  className="px-2.5 py-1 rounded-md border border-slate-700 bg-[#070B14] text-[11px] text-slate-200 hover:border-cyan-400 flex items-center gap-1"
                >
                  <Download className="w-3 h-3" />
                  Baixar
                </a>
              </div>
            )}
          </div>

          <div className="flex-1 overflow-auto p-4 font-mono text-[12px] leading-relaxed bg-[#060913]">
            {loadingFile ? (
              <div className="space-y-2">
                {Array.from({ length: 10 }).map((_, i) => (
                  <div key={i} className="h-4 rounded bg-slate-800/50 animate-pulse" />
                ))}
              </div>
            ) : !fileData ? (
              <div className="text-slate-500 text-xs">
                Selecione um arquivo do projeto Android para visualizar seu conteúdo.
              </div>
            ) : fileData.isBinary ? (
              <div className="text-slate-400 text-xs">
                Arquivo binário ({formatBytes(fileData.size)}). Use o botão &ldquo;Baixar&rdquo;
                acima para salvar localmente.
              </div>
            ) : (
              <pre className="text-slate-200 whitespace-pre-wrap break-words">
                {fileData.content}
              </pre>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
