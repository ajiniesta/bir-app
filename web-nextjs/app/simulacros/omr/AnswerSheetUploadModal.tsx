"use client";

import { useEffect, useRef, useState } from "react";
import { rasterizeUploadedSheet } from "./fileRasterizer";
import {
  scanOmrSheet,
  OmrQuestionSpec,
  OmrScanResult,
} from "./omrScanner";
import { OMR_LETTERS, getBubbleCenter } from "./omrLayout";

export interface BulkAnswerPayloadItem {
  position: number;
  letter: string;
}

interface AnswerSheetUploadModalProps {
  isOpen: boolean;
  onClose: () => void;
  examTitle: string;
  questions: OmrQuestionSpec[];
  existingAnsweredCount?: number;
  onApplyAnswers: (answers: BulkAnswerPayloadItem[]) => Promise<void>;
}

type FilterTab = "ALL" | "AMBIGUOUS" | "BLANK";

export default function AnswerSheetUploadModal(props: AnswerSheetUploadModalProps) {
  if (!props.isOpen) {
    return null;
  }
  return <AnswerSheetUploadModalDialog {...props} />;
}

function AnswerSheetUploadModalDialog({
  onClose,
  examTitle,
  questions,
  existingAnsweredCount = 0,
  onApplyAnswers,
}: AnswerSheetUploadModalProps) {
  const [scanning, setScanning] = useState(false);
  const [applying, setApplying] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fileName, setFileName] = useState<string | null>(null);
  const [scanResult, setScanResult] = useState<OmrScanResult | null>(null);
  const [selectedByPos, setSelectedByPos] = useState<Record<number, string | null>>({});
  const [ambiguousPositions, setAmbiguousPositions] = useState<Set<number>>(new Set());
  const [filterTab, setFilterTab] = useState<FilterTab>("ALL");

  const previewCanvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = previewCanvasRef.current;
    if (!canvas || !scanResult) return;
    if (typeof navigator !== "undefined" && /jsdom/i.test(navigator.userAgent)) {
      return;
    }

    try {
      const ctx = canvas.getContext?.("2d");
      if (!ctx || typeof ImageData === "undefined") return;

      const { width, height, data } = scanResult.warpedImage;
      canvas.width = width;
      canvas.height = height;
      const imgData = new ImageData(new Uint8ClampedArray(data), width, height);
      ctx.putImageData(imgData, 0, 0);

      for (const q of questions) {
        const chosen = selectedByPos[q.position];
        const isAmbiguous = ambiguousPositions.has(q.position) && !chosen;

        if (chosen) {
          const optIdx = OMR_LETTERS.indexOf(chosen as (typeof OMR_LETTERS)[number]);
          if (optIdx >= 0) {
            const { cx, cy, radius } = getBubbleCenter(q.position, optIdx);
            ctx.beginPath();
            ctx.arc(cx, cy, radius + 3, 0, Math.PI * 2);
            ctx.strokeStyle = "#059669";
            ctx.lineWidth = 3;
            ctx.stroke();
          }
        } else if (isAmbiguous) {
          for (const opt of q.options) {
            const optIdx = OMR_LETTERS.indexOf(opt as (typeof OMR_LETTERS)[number]);
            if (optIdx >= 0) {
              const { cx, cy, radius } = getBubbleCenter(q.position, optIdx);
              ctx.beginPath();
              ctx.arc(cx, cy, radius + 3, 0, Math.PI * 2);
              ctx.strokeStyle = "#d97706";
              ctx.lineWidth = 2.5;
              ctx.stroke();
            }
          }
        }
      }
    } catch {
      // Ignore preview canvas drawing errors in headless test environments
    }
  }, [scanResult, selectedByPos, ambiguousPositions, questions]);

  async function processFile(file: File) {
    setError(null);
    setScanning(true);
    setFileName(file.name);

    try {
      const candidateImages = await rasterizeUploadedSheet(file);
      let detected: OmrScanResult | null = null;
      let lastErr: unknown = null;

      for (const raster of candidateImages) {
        try {
          detected = scanOmrSheet(raster, questions);
          break;
        } catch (err) {
          lastErr = err;
        }
      }

      if (!detected) {
        throw lastErr instanceof Error
          ? lastErr
          : new Error("No se pudo leer la hoja de respuestas en el archivo seleccionado.");
      }

      const initialMap: Record<number, string | null> = {};
      const ambigSet = new Set<number>();
      for (const item of detected.items) {
        initialMap[item.position] = item.selectedLetter;
        if (item.status === "AMBIGUOUS") {
          ambigSet.add(item.position);
        }
      }

      setScanResult(detected);
      setSelectedByPos(initialMap);
      setAmbiguousPositions(ambigSet);
      setFilterTab(ambigSet.size > 0 ? "AMBIGUOUS" : "ALL");
    } catch (err: unknown) {
      setScanResult(null);
      setError(
        err instanceof Error
          ? err.message
          : "Error inesperado al procesar la hoja escaneada."
      );
    } finally {
      setScanning(false);
    }
  }

  function handleFileChange(e: React.ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    if (file) {
      void processFile(file);
    }
  }

  function handleDrop(e: React.DragEvent<HTMLLabelElement>) {
    e.preventDefault();
    const file = e.dataTransfer.files?.[0];
    if (file) {
      void processFile(file);
    }
  }

  function handleToggleLetter(position: number, letter: string) {
    setSelectedByPos((prev) => ({
      ...prev,
      [position]: prev[position] === letter ? null : letter,
    }));
    setAmbiguousPositions((prev) => {
      if (!prev.has(position)) return prev;
      const next = new Set(prev);
      next.delete(position);
      return next;
    });
  }

  async function handleConfirmApply() {
    setError(null);
    setApplying(true);
    try {
      const payload: BulkAnswerPayloadItem[] = [];
      for (const q of questions) {
        const letter = selectedByPos[q.position];
        if (letter) {
          payload.push({ position: q.position, letter });
        }
      }
      await onApplyAnswers(payload);
    } catch (err: unknown) {
      setError(
        err instanceof Error
          ? err.message
          : "No se pudieron guardar las respuestas en el simulacro."
      );
      setApplying(false);
    }
  }

  const totalQuestions = questions.length;
  const answeredCount = questions.filter((q) => Boolean(selectedByPos[q.position])).length;
  const unresolvedAmbiguousCount = questions.filter(
    (q) => ambiguousPositions.has(q.position) && !selectedByPos[q.position]
  ).length;
  const blankCount = totalQuestions - answeredCount - unresolvedAmbiguousCount;

  const visibleQuestions = questions.filter((q) => {
    if (filterTab === "AMBIGUOUS") {
      return ambiguousPositions.has(q.position) && !selectedByPos[q.position];
    }
    if (filterTab === "BLANK") {
      return !selectedByPos[q.position] && !ambiguousPositions.has(q.position);
    }
    return true;
  });

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="omr-upload-modal-title"
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-xs p-4 overflow-y-auto"
    >
      <div className="w-full max-w-4xl rounded-2xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 shadow-xl overflow-hidden my-auto">
        {/* Modal Header */}
        <div className="flex items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 px-6 py-4">
          <div>
            <h2
              id="omr-upload-modal-title"
              className="text-lg font-bold text-slate-900 dark:text-white"
            >
              Subir hoja de respuestas escaneada
            </h2>
            <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
              {examTitle} ({totalQuestions} preguntas) — Las respuestas se cargarán dejando el simulacro abierto para revisar y entregar.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={applying}
            className="rounded-lg p-1.5 text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors"
            aria-label="Cerrar"
          >
            ✕
          </button>
        </div>

        {/* Body */}
        <div className="p-6 space-y-5 max-h-[78vh] overflow-y-auto">
          {error && (
            <div className="rounded-lg bg-red-50 dark:bg-red-950/40 p-3.5 text-xs text-red-800 dark:text-red-300 border border-red-200 dark:border-red-900/60">
              {error}
            </div>
          )}

          {existingAnsweredCount > 0 && (
            <div className="rounded-lg bg-amber-50 dark:bg-amber-950/40 p-3 text-xs text-amber-800 dark:text-amber-300 border border-amber-200 dark:border-amber-800/60">
              El intento en curso ya tiene <strong>{existingAnsweredCount}</strong> respuestas guardadas. Al rellenar el simulacro se reemplazarán por las respuestas de esta hoja.
            </div>
          )}

          {!scanResult ? (
            <label
              onDragOver={(e) => e.preventDefault()}
              onDrop={handleDrop}
              className="flex flex-col items-center justify-center rounded-2xl border-2 border-dashed border-slate-300 dark:border-slate-700 bg-slate-50/70 dark:bg-slate-800/40 hover:border-blue-500 dark:hover:border-blue-400 p-8 text-center cursor-pointer transition-colors"
            >
              <input
                type="file"
                aria-label="Seleccionar hoja de respuestas escaneada"
                accept="image/jpeg,image/png,image/webp,application/pdf,.pdf"
                onChange={handleFileChange}
                disabled={scanning}
                className="sr-only"
              />
              <div className="text-3xl mb-2">📄</div>
              <div className="text-sm font-semibold text-slate-900 dark:text-white">
                {scanning
                  ? `Analizando ${fileName || "archivo"}...`
                  : "Haz clic para seleccionar o arrastra aquí tu hoja escaneada"}
              </div>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1 max-w-md">
                Formatos admitidos: imagen (JPG, PNG, WebP) o PDF escaneado. Asegúrate de que se vean las 4 marcas negras de las esquinas.
              </p>
            </label>
          ) : (
            <div className="space-y-4">
              {/* Summary Bar */}
              <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-800 p-3.5">
                <div className="flex flex-wrap items-center gap-3 text-xs">
                  <span className="inline-flex items-center gap-1.5 rounded-md bg-emerald-50 dark:bg-emerald-900/40 border border-emerald-200 dark:border-emerald-800 px-2.5 py-1 font-semibold text-emerald-800 dark:text-emerald-300">
                    Detectadas: {answeredCount} / {totalQuestions}
                  </span>
                  <span className="inline-flex items-center gap-1.5 rounded-md bg-slate-100 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 px-2.5 py-1 font-semibold text-slate-700 dark:text-slate-300">
                    En blanco: {blankCount}
                  </span>
                  {unresolvedAmbiguousCount > 0 && (
                    <span className="inline-flex items-center gap-1.5 rounded-md bg-amber-50 dark:bg-amber-900/40 border border-amber-200 dark:border-amber-800 px-2.5 py-1 font-semibold text-amber-800 dark:text-amber-300">
                      Dudosas / doble marca: {unresolvedAmbiguousCount}
                    </span>
                  )}
                </div>

                <label className="text-xs font-semibold text-blue-600 dark:text-blue-400 hover:underline cursor-pointer">
                  <input
                    type="file"
                    aria-label="Seleccionar hoja de respuestas escaneada"
                    accept="image/jpeg,image/png,image/webp,application/pdf,.pdf"
                    onChange={handleFileChange}
                    disabled={scanning || applying}
                    className="sr-only"
                  />
                  Cambiar archivo ({fileName})
                </label>
              </div>

              {/* Split View: Aligned Sheet Preview + Editable Grid */}
              <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
                <div className="lg:col-span-5 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-100 dark:bg-slate-950 p-2 flex flex-col items-center">
                  <div className="text-[11px] font-semibold text-slate-500 dark:text-slate-400 mb-1.5 self-start">
                    Vista previa alineada{scanResult.rotationDegrees > 0 ? ` (rotada ${scanResult.rotationDegrees}°)` : ""}
                  </div>
                  <canvas
                    ref={previewCanvasRef}
                    className="w-full max-h-80 object-contain rounded bg-white"
                  />
                </div>

                <div className="lg:col-span-7 flex flex-col rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-hidden">
                  <div className="flex items-center gap-1.5 border-b border-slate-200 dark:border-slate-800 px-3 py-2 bg-slate-50 dark:bg-slate-800/50 text-xs">
                    <button
                      type="button"
                      onClick={() => setFilterTab("ALL")}
                      className={`rounded-md px-2.5 py-1 font-semibold transition-colors ${
                        filterTab === "ALL"
                          ? "bg-blue-600 text-white"
                          : "text-slate-600 dark:text-slate-300 hover:bg-slate-200/70 dark:hover:bg-slate-700"
                      }`}
                    >
                      Todas ({totalQuestions})
                    </button>
                    <button
                      type="button"
                      onClick={() => setFilterTab("AMBIGUOUS")}
                      className={`rounded-md px-2.5 py-1 font-semibold transition-colors ${
                        filterTab === "AMBIGUOUS"
                          ? "bg-amber-600 text-white"
                          : "text-slate-600 dark:text-slate-300 hover:bg-slate-200/70 dark:hover:bg-slate-700"
                      }`}
                    >
                      Dudosas ({unresolvedAmbiguousCount})
                    </button>
                    <button
                      type="button"
                      onClick={() => setFilterTab("BLANK")}
                      className={`rounded-md px-2.5 py-1 font-semibold transition-colors ${
                        filterTab === "BLANK"
                          ? "bg-slate-700 text-white"
                          : "text-slate-600 dark:text-slate-300 hover:bg-slate-200/70 dark:hover:bg-slate-700"
                      }`}
                    >
                      En blanco ({blankCount})
                    </button>
                  </div>

                  <div className="p-3 max-h-72 overflow-y-auto grid grid-cols-2 sm:grid-cols-3 gap-2">
                    {visibleQuestions.length === 0 ? (
                      <div className="col-span-full py-8 text-center text-xs text-slate-500 dark:text-slate-400">
                        No hay preguntas en este filtro.
                      </div>
                    ) : (
                      visibleQuestions.map((q) => {
                        const chosen = selectedByPos[q.position];
                        const isAmbig = ambiguousPositions.has(q.position) && !chosen;
                        return (
                          <div
                            key={q.position}
                            className={`flex items-center justify-between rounded-lg border px-2 py-1.5 text-xs ${
                              isAmbig
                                ? "border-amber-400 bg-amber-50/60 dark:bg-amber-950/30 dark:border-amber-700"
                                : "border-slate-200 dark:border-slate-800"
                            }`}
                          >
                            <span className="font-bold text-slate-700 dark:text-slate-300 w-7">
                              {q.position}.
                            </span>
                            <div className="flex items-center gap-1">
                              {q.options.map((opt) => {
                                const letter = opt.toUpperCase();
                                const active = chosen === letter;
                                return (
                                  <button
                                    key={letter}
                                    type="button"
                                    onClick={() => handleToggleLetter(q.position, letter)}
                                    className={`w-6 h-6 rounded-full text-[11px] font-bold transition-colors ${
                                      active
                                        ? "bg-emerald-600 text-white"
                                        : "border border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800"
                                    }`}
                                  >
                                    {letter}
                                  </button>
                                );
                              })}
                            </div>
                          </div>
                        );
                      })
                    )}
                  </div>
                </div>
              </div>
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="flex items-center justify-end gap-3 border-t border-slate-200 dark:border-slate-800 px-6 py-4 bg-slate-50/60 dark:bg-slate-900">
          <button
            type="button"
            onClick={onClose}
            disabled={applying}
            className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-4 py-2 text-xs font-semibold text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors"
          >
            Cancelar
          </button>
          {scanResult && (
            <button
              type="button"
              onClick={handleConfirmApply}
              disabled={applying}
              className="rounded-lg bg-blue-600 hover:bg-blue-700 px-4 py-2 text-xs font-semibold text-white shadow-xs transition-colors disabled:opacity-50"
            >
              {applying ? "Guardando respuestas..." : "Rellenar simulacro"}
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
