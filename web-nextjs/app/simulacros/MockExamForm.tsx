"use client";

import { useState, useEffect, useRef, useCallback } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  ExamType,
  QuestionSummary,
  MockExamResponse,
  BankMetadata,
  SimulacroQuestionPage,
} from "./types";
import { getQuestionTags } from "@/app/lib/questionTags";

interface MockExamFormProps {
  initialExam?: MockExamResponse | null;
  examTypes: ExamType[];
  initialPage?: SimulacroQuestionPage | null;
  initialMetadata?: BankMetadata | null;
  accessToken?: string;
}

const MAX_QUESTIONS = 210;
const PAGE_SIZE = 20;

export default function MockExamForm({
  initialExam,
  examTypes,
  initialPage,
  initialMetadata,
  accessToken,
}: MockExamFormProps) {
  const router = useRouter();
  const isEditing = Boolean(initialExam?.id);

  const [title, setTitle] = useState<string>(initialExam?.title || "");
  const [description, setDescription] = useState<string>(initialExam?.description || "");

  const initialExamTypeId =
    initialExam?.examTypeId ||
    examTypes.find((et) => et.code === initialExam?.examTypeCode)?.id ||
    "";
  const [examTypeId, setExamTypeId] = useState<string | number>(initialExamTypeId);

  const [selectedIds, setSelectedIds] = useState<number[]>(() => {
    if (!initialExam?.questions) return [];
    return initialExam.questions.map((q) => q.questionId);
  });

  // Paginated questions & bank metadata state
  const [pageItems, setPageItems] = useState<QuestionSummary[]>(initialPage?.items || []);
  const [page, setPage] = useState<number>(initialPage?.page || 1);
  const [totalPages, setTotalPages] = useState<number>(initialPage?.totalPages || 0);
  const [totalMatching, setTotalMatching] = useState<number>(initialPage?.total || 0);
  const [categories, setCategories] = useState<string[]>(initialMetadata?.categories || []);
  const [tags, setTags] = useState<string[]>(initialMetadata?.tags || []);
  const [loadingPage, setLoadingPage] = useState<boolean>(false);
  const [loadingBatch, setLoadingBatch] = useState<boolean>(false);

  // Filters
  const [searchText, setSearchText] = useState("");
  const [selectedCategory, setSelectedCategory] = useState<string | null>(null);
  const [selectedTag, setSelectedTag] = useState<string>("");
  const [randomCount, setRandomCount] = useState<number>(10);

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const currentExamType = examTypes.find((et) => String(et.id) === String(examTypeId));
  const currentBankCode = currentExamType?.code || "";

  const skipInitialPageLoadRef = useRef<boolean>(Boolean(initialPage && currentBankCode));
  const skipInitialMetaLoadRef = useRef<boolean>(Boolean(initialMetadata && currentBankCode));

  const buildAuthHeaders = useCallback((): Record<string, string> => {
    const headers: Record<string, string> = {
      Accept: "application/json",
    };
    if (accessToken) {
      headers.Authorization = `Bearer ${accessToken}`;
    }
    return headers;
  }, [accessToken]);

  // Load bank metadata (categories & tags) when bank changes
  useEffect(() => {
    if (!currentBankCode) {
      setCategories([]);
      setTags([]);
      return;
    }
    if (skipInitialMetaLoadRef.current) {
      skipInitialMetaLoadRef.current = false;
      return;
    }

    let cancelled = false;
    (async () => {
      try {
        const res = await fetch(
          `/api/questions/bank-metadata?examType=${encodeURIComponent(currentBankCode)}`,
          {
            method: "GET",
            headers: buildAuthHeaders(),
          }
        );
        if (res.ok && !cancelled) {
          const data: BankMetadata = await res.json();
          setCategories(Array.isArray(data?.categories) ? data.categories : []);
          setTags(Array.isArray(data?.tags) ? data.tags : []);
        }
      } catch {}
    })();

    return () => {
      cancelled = true;
    };
  }, [currentBankCode, buildAuthHeaders]);

  // Load paginated slice when bank, page, category, or searchText changes
  useEffect(() => {
    if (!currentBankCode) {
      setPageItems([]);
      setTotalPages(0);
      setTotalMatching(0);
      return;
    }
    if (skipInitialPageLoadRef.current) {
      skipInitialPageLoadRef.current = false;
      return;
    }

    let cancelled = false;
    setLoadingPage(true);

    const params = new URLSearchParams({
      examType: currentBankCode,
      page: String(page),
      size: String(PAGE_SIZE),
    });
    if (selectedCategory) {
      params.set("category", selectedCategory);
    }
    if (searchText.trim()) {
      params.set("q", searchText.trim());
    }

    (async () => {
      try {
        const res = await fetch(`/api/questions/page?${params.toString()}`, {
          method: "GET",
          headers: buildAuthHeaders(),
        });
        if (res.ok && !cancelled) {
          const data: SimulacroQuestionPage = await res.json();
          setPageItems(Array.isArray(data?.items) ? data.items : []);
          setPage(typeof data?.page === "number" ? data.page : 1);
          setTotalPages(typeof data?.totalPages === "number" ? data.totalPages : 0);
          setTotalMatching(typeof data?.total === "number" ? data.total : 0);
        }
      } catch {
        if (!cancelled) {
          setPageItems([]);
        }
      } finally {
        if (!cancelled) {
          setLoadingPage(false);
        }
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [currentBankCode, page, selectedCategory, searchText, buildAuthHeaders]);

  function handleToggleQuestion(id: number) {
    if (selectedIds.includes(id)) {
      setSelectedIds(selectedIds.filter((item) => item !== id));
    } else {
      if (selectedIds.length >= MAX_QUESTIONS) {
        setError(`No puedes seleccionar más de ${MAX_QUESTIONS} preguntas.`);
        return;
      }
      setSelectedIds([...selectedIds, id]);
    }
  }

  async function handleAddTagged() {
    if (!selectedTag || !currentBankCode) return;
    setError(null);
    setLoadingBatch(true);
    try {
      const params = new URLSearchParams({
        examType: currentBankCode,
        tag: selectedTag,
      });
      const res = await fetch(`/api/questions/ids?${params.toString()}`, {
        method: "GET",
        headers: buildAuthHeaders(),
      });
      if (!res.ok) {
        throw new Error("No se pudieron cargar las preguntas del tag seleccionado.");
      }
      const matchingIds: number[] = await res.json();
      setSelectedIds((prev) => {
        const next = [...prev];
        for (const id of matchingIds) {
          if (!next.includes(id) && next.length < MAX_QUESTIONS) {
            next.push(id);
          }
        }
        return next;
      });
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Error al añadir preguntas del tag");
    } finally {
      setLoadingBatch(false);
    }
  }

  async function handleAddRandom() {
    if (!currentBankCode) return;
    setError(null);
    setLoadingBatch(true);
    try {
      const params = new URLSearchParams({
        examType: currentBankCode,
      });
      if (selectedCategory) {
        params.set("category", selectedCategory);
      }
      if (searchText.trim()) {
        params.set("q", searchText.trim());
      }
      const res = await fetch(`/api/questions/ids?${params.toString()}`, {
        method: "GET",
        headers: buildAuthHeaders(),
      });
      if (!res.ok) {
        throw new Error("No se pudieron obtener preguntas aleatorias del banco.");
      }
      const matchingIds: number[] = await res.json();
      const count = Math.max(1, Math.min(randomCount, MAX_QUESTIONS));
      setSelectedIds((prev) => {
        const available = matchingIds.filter((id) => !prev.includes(id));
        const shuffled = [...available];
        for (let i = shuffled.length - 1; i > 0; i--) {
          const j = Math.floor(Math.random() * (i + 1));
          [shuffled[i], shuffled[j]] = [shuffled[j], shuffled[i]];
        }
        const toAdd = shuffled.slice(0, Math.min(count, MAX_QUESTIONS - prev.length));
        return [...prev, ...toAdd];
      });
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Error al añadir preguntas al azar");
    } finally {
      setLoadingBatch(false);
    }
  }

  function handleSelectVisible() {
    const newIds = [...selectedIds];
    for (const q of pageItems) {
      if (!newIds.includes(q.id) && newIds.length < MAX_QUESTIONS) {
        newIds.push(q.id);
      }
    }
    setSelectedIds(newIds);
  }

  function handleClearSelection() {
    setSelectedIds([]);
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);

    if (!title.trim()) {
      setError("El título es obligatorio.");
      return;
    }

    if (!examTypeId) {
      setError("Debes seleccionar un banco de preguntas.");
      return;
    }

    if (selectedIds.length === 0) {
      setError("Debes seleccionar al menos una pregunta para el simulacro.");
      return;
    }

    if (selectedIds.length > MAX_QUESTIONS) {
      setError(`No puedes seleccionar más de ${MAX_QUESTIONS} preguntas.`);
      return;
    }

    setSubmitting(true);

    try {
      const headers: Record<string, string> = {
        "Content-Type": "application/json",
      };
      if (accessToken) {
        headers.Authorization = `Bearer ${accessToken}`;
      }

      const body = {
        title: title.trim(),
        description: description.trim() || null,
        examTypeId: Number(examTypeId),
        questionIds: selectedIds,
      };

      const url = isEditing
        ? `/api/mock-exams/${initialExam?.id}`
        : `/api/mock-exams`;
      const method = isEditing ? "PUT" : "POST";

      const res = await fetch(url, {
        method,
        headers,
        body: JSON.stringify(body),
      });

      if (!res.ok) {
        const errData = await res.json().catch(() => null);
        throw new Error(errData?.error || "Error al guardar el simulacro");
      }

      const saved = await res.json();
      router.push(`/simulacros/${saved.id}`);
      router.refresh?.();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Error inesperado");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-6 bg-white dark:bg-slate-900 p-6 sm:p-8 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs">
      {error && (
        <div className="rounded-lg bg-red-50 dark:bg-red-950/40 p-4 text-sm text-red-800 dark:text-red-300 border border-red-200 dark:border-red-900/60">
          {error}
        </div>
      )}

      <div>
        <label htmlFor="title" className="block text-sm font-semibold text-slate-700 dark:text-slate-300 mb-1.5">
          Título
        </label>
        <input
          id="title"
          name="title"
          type="text"
          maxLength={200}
          required
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          placeholder="Simulacro MIR 2026 - Bloque 1"
          className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3.5 py-2 text-sm text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 transition-colors"
        />
      </div>

      <div>
        <label htmlFor="description" className="block text-sm font-semibold text-slate-700 dark:text-slate-300 mb-1.5">
          Descripción
        </label>
        <textarea
          id="description"
          name="description"
          rows={2}
          value={description}
          onChange={(e) => setDescription(e.target.value)}
          placeholder="Opcional"
          className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3.5 py-2 text-sm text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 transition-colors"
        />
      </div>

      <div>
        <label htmlFor="examTypeId" className="block text-sm font-semibold text-slate-700 dark:text-slate-300 mb-1.5">
          Banco de preguntas
        </label>
        <select
          id="examTypeId"
          name="examTypeId"
          required
          value={examTypeId}
          onChange={(e) => {
            setExamTypeId(e.target.value);
            setSelectedIds([]);
            setSelectedCategory(null);
            setSelectedTag("");
            setSearchText("");
            setPage(1);
          }}
          className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3.5 py-2 text-sm text-slate-900 dark:text-slate-100 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 transition-colors"
        >
          <option value="">Selecciona un tipo de examen</option>
          {examTypes.map((et) => (
            <option key={et.id} value={et.id}>
              {et.code} - {et.name}
            </option>
          ))}
        </select>
        <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
          Todas las preguntas del simulacro deben ser de este banco.
        </p>
      </div>

      {!examTypeId ? (
        <div className="rounded-xl bg-blue-50 dark:bg-blue-950/40 p-4 text-sm text-blue-900 dark:text-blue-300 border border-blue-200 dark:border-blue-800/60">
          Selecciona primero un banco de preguntas para ver sus preguntas.
        </div>
      ) : (
        <div className="space-y-4 pt-4 border-t border-slate-200 dark:border-slate-800">
          <div className="flex items-center justify-between">
            <h2 className="text-base font-bold text-slate-900 dark:text-white">Preguntas</h2>
            <span className="text-xs text-slate-600 dark:text-slate-400 font-medium">
              Seleccionadas: {selectedIds.length} / {MAX_QUESTIONS}
            </span>
          </div>

          <p className="text-xs text-slate-500 dark:text-slate-400">
            Elige las preguntas en el orden en que quieres que aparezcan. Máximo {MAX_QUESTIONS} preguntas.
          </p>

          {/* Search bar */}
          <div>
            <label htmlFor="questionSearch" className="block text-xs font-semibold text-slate-600 dark:text-slate-400 mb-1">
              Buscar
            </label>
            <input
              id="questionSearch"
              type="search"
              placeholder="Buscar por enunciado (ignora mayúsculas y tildes)..."
              value={searchText}
              onChange={(e) => {
                setSearchText(e.target.value);
                setPage(1);
              }}
              className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-1.5 text-xs text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 transition-colors"
            />
          </div>

          {/* Categories chips */}
          {categories.length > 0 && (
            <div>
              <div className="text-xs font-semibold text-slate-600 dark:text-slate-400 mb-1">Categorías</div>
              <div className="flex flex-wrap gap-1">
                <button
                  type="button"
                  onClick={() => {
                    setSelectedCategory(null);
                    setPage(1);
                  }}
                  className={`rounded-full px-2.5 py-1 text-xs font-medium transition-colors ${
                    selectedCategory === null
                      ? "bg-blue-600 text-white"
                      : "bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-700"
                  }`}
                >
                  Todas
                </button>
                {categories.map((cat) => (
                  <button
                    key={cat}
                    type="button"
                    onClick={() => {
                      setSelectedCategory(selectedCategory === cat ? null : cat);
                      setPage(1);
                    }}
                    className={`rounded-full px-2.5 py-1 text-xs font-medium transition-colors ${
                      selectedCategory === cat
                        ? "bg-blue-600 text-white"
                        : "bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-700"
                    }`}
                  >
                    {cat}
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Tag selector */}
          {tags.length > 0 && (
            <div className="flex flex-wrap items-end gap-2">
              <div>
                <label htmlFor="tagSelect" className="block text-xs font-semibold text-slate-600 dark:text-slate-400 mb-1">
                  Añadir por tag
                </label>
                <select
                  id="tagSelect"
                  value={selectedTag}
                  onChange={(e) => setSelectedTag(e.target.value)}
                  className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-1.5 text-xs text-slate-900 dark:text-slate-100 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 transition-colors"
                >
                  <option value="">Selecciona un tag...</option>
                  {tags.map((t) => (
                    <option key={t} value={t}>
                      #{t}
                    </option>
                  ))}
                </select>
              </div>
              <button
                type="button"
                onClick={handleAddTagged}
                disabled={!selectedTag || loadingBatch}
                className="rounded-lg border border-blue-600 dark:border-blue-500 bg-white dark:bg-slate-800 px-3 py-1.5 text-xs font-semibold text-blue-600 dark:text-blue-400 hover:bg-blue-50 dark:hover:bg-slate-700 transition-colors disabled:opacity-50"
              >
                Añadir todas del tag
              </button>
            </div>
          )}

          {/* Batch tools */}
          <div className="flex flex-wrap items-center gap-2 pt-2">
            <div className="flex items-center gap-1">
              <label htmlFor="randomCount" className="text-xs font-semibold text-slate-600 dark:text-slate-400">
                Nº:
              </label>
              <input
                id="randomCount"
                type="number"
                min={1}
                max={MAX_QUESTIONS}
                value={randomCount}
                onChange={(e) => setRandomCount(Number(e.target.value))}
                className="w-16 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-2 py-1 text-xs text-slate-900 dark:text-slate-100 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 transition-colors"
              />
            </div>
            <button
              type="button"
              onClick={handleAddRandom}
              disabled={loadingBatch}
              className="rounded-lg border border-blue-600 dark:border-blue-500 bg-white dark:bg-slate-800 px-2.5 py-1 text-xs font-semibold text-blue-600 dark:text-blue-400 hover:bg-blue-50 dark:hover:bg-slate-700 transition-colors disabled:opacity-50"
            >
              Añadir al azar
            </button>
            <button
              type="button"
              onClick={handleSelectVisible}
              disabled={pageItems.length === 0}
              className="rounded-lg border border-blue-600 dark:border-blue-500 bg-white dark:bg-slate-800 px-2.5 py-1 text-xs font-semibold text-blue-600 dark:text-blue-400 hover:bg-blue-50 dark:hover:bg-slate-700 transition-colors disabled:opacity-50"
            >
              Seleccionar visibles
            </button>
            <button
              type="button"
              onClick={handleClearSelection}
              className="rounded-lg border border-red-300 dark:border-red-900/60 bg-white dark:bg-slate-800 px-2.5 py-1 text-xs font-semibold text-red-600 dark:text-red-400 hover:bg-red-50 dark:hover:bg-slate-950/40 transition-colors"
            >
              Vaciar selección
            </button>
          </div>

          {/* Question List */}
          <div className="max-h-80 overflow-y-auto rounded-xl border border-slate-200 dark:border-slate-800 divide-y divide-slate-100 dark:divide-slate-800 p-2 bg-slate-50/50 dark:bg-slate-950/30">
            {loadingPage && pageItems.length === 0 ? (
              <div className="p-4 text-center text-xs text-slate-500 dark:text-slate-400">
                Cargando preguntas...
              </div>
            ) : pageItems.length === 0 ? (
              <div className="p-4 text-center text-xs text-slate-500 dark:text-slate-400">
                No hay preguntas que coincidan con los filtros.
              </div>
            ) : (
              pageItems.map((q) => {
                const isChecked = selectedIds.includes(q.id);
                return (
                  <label
                    key={q.id}
                    htmlFor={`q_${q.id}`}
                    className="flex items-start gap-3 p-2 hover:bg-white dark:hover:bg-slate-800 rounded-lg cursor-pointer transition-colors"
                  >
                    <input
                      id={`q_${q.id}`}
                      type="checkbox"
                      checked={isChecked}
                      onChange={() => handleToggleQuestion(q.id)}
                      className="mt-0.5 h-4 w-4 rounded border-slate-300 dark:border-slate-700 text-blue-600 focus:ring-blue-500"
                    />
                    <div className="text-xs text-slate-900 dark:text-slate-100 leading-snug">
                      <span className="font-semibold text-slate-600 dark:text-slate-400 mr-1.5">[{q.examTypeCode}]</span>
                      <span>{q.text}</span>
                      {q.category && (
                        <span className="text-slate-500 dark:text-slate-400 ml-1.5">({q.category})</span>
                      )}
                      {getQuestionTags(q).map((t) => (
                        <span
                          key={t}
                          className="ml-1.5 rounded bg-amber-50 dark:bg-amber-900/40 border border-amber-200 dark:border-amber-800 px-1 py-0.5 text-amber-700 dark:text-amber-300 font-medium"
                        >
                          #{t}
                        </span>
                      ))}
                    </div>
                  </label>
                );
              })
            )}
          </div>

          {/* Pagination bar */}
          {totalMatching > 0 && (
            <div className="flex items-center justify-between text-xs text-slate-600 dark:text-slate-400 pt-1">
              <span>
                Página {page} de {Math.max(1, totalPages)} · {totalMatching} preguntas
              </span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  disabled={page <= 1 || loadingPage}
                  onClick={() => setPage((p) => Math.max(1, p - 1))}
                  className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-2.5 py-1 text-xs font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors disabled:opacity-50"
                >
                  Anterior
                </button>
                <button
                  type="button"
                  disabled={page >= totalPages || loadingPage}
                  onClick={() => setPage((p) => p + 1)}
                  className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-2.5 py-1 text-xs font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors disabled:opacity-50"
                >
                  Siguiente
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Buttons */}
      <div className="flex items-center gap-3 pt-4 border-t border-slate-200 dark:border-slate-800">
        <button
          type="submit"
          disabled={submitting}
          className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-xs hover:bg-blue-700 transition-colors disabled:opacity-50"
        >
          {submitting
            ? "Guardando..."
            : isEditing
            ? "Guardar cambios"
            : "Crear simulacro"}
        </button>
        <Link
          href="/simulacros"
          className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-4 py-2 text-sm font-semibold text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors"
        >
          Cancelar
        </Link>
      </div>
    </form>
  );
}
