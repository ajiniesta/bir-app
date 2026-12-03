import { redirect } from "next/navigation";
import { auth } from "@/auth";
import PrintButton from "./PrintButton";
import OmrAnswerSheet from "../../omr/OmrAnswerSheet";
import { MockExamResponse } from "../../types";
import { getQuestionTags } from "@/app/lib/questionTags";

export const instant = false;

interface SimulacroPdfPageProps {
  params: Promise<{
    id: string;
  }>;
}

export default async function SimulacroPdfPage(props: SimulacroPdfPageProps) {
  const session = await auth();

  if (!session?.user) {
    redirect("/login");
    return null;
  }

  const user = session.user as {
    name?: string | null;
    role?: string;
    roles?: string[];
    accessToken?: string;
  };

  const { id } = await props.params;
  const apiBaseUrl = process.env.API_BASE_URL || "http://localhost:18080";
  const headers: Record<string, string> = {
    Accept: "application/json",
  };
  if (user.accessToken) {
    headers.Authorization = `Bearer ${user.accessToken}`;
  }

  let mockExam: MockExamResponse | null = null;
  let unauthorized = false;
  try {
    const res = await fetch(`${apiBaseUrl}/api/mock-exams/${id}`, {
      method: "GET",
      headers,
      cache: "no-store",
    });
    if (res.status === 401) {
      unauthorized = true;
    } else if (res.ok) {
      mockExam = await res.json();
    }
  } catch {}

  if (unauthorized) {
    redirect("/logout");
    return null;
  }

  if (!mockExam) {
    return (
      <div className="min-h-screen bg-slate-50 dark:bg-slate-950 p-8 text-center text-sm text-slate-500 dark:text-slate-400">
        Simulacro no encontrado.
      </div>
    );
  }

  const todayStr = new Date().toLocaleDateString("es-ES", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });

  return (
    <div className="bg-white dark:bg-slate-900 min-h-screen text-slate-900 dark:text-slate-100 p-6 sm:p-12 max-w-4xl mx-auto print:bg-white print:text-black print:p-0 print:max-w-none transition-colors">
      <style>{`
        @media print {
          @page {
            size: A4 portrait;
            margin: 9mm;
          }
          html[data-print-sheet-only="true"] .omr-questions-block {
            display: none !important;
          }
          html[data-print-sheet-only="true"] .omr-sheet-section {
            break-before: auto !important;
            page-break-before: auto !important;
          }
        }
      `}</style>

      {/* Top action for screen */}
      <div className="print:hidden mb-6 flex flex-wrap items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-4">
        <a
          href={`/simulacros/${mockExam.id}`}
          className="text-xs font-semibold text-blue-600 dark:text-blue-400 hover:underline"
        >
          ← Volver al simulacro
        </a>
        <PrintButton />
      </div>

      {/* Header + Questions list */}
      <div className="omr-questions-block">
        <header className="border-b-2 border-slate-900 dark:border-slate-200 print:border-black pb-4 mb-6">
          <div className="text-xs uppercase tracking-widest text-slate-600 dark:text-slate-400 print:text-gray-600 font-bold">
            BirApp
          </div>
          <h1 className="text-2xl font-bold mt-1 mb-2 text-slate-900 dark:text-white print:text-black">
            {mockExam.title}
          </h1>
          <div className="flex flex-wrap gap-x-6 gap-y-1 text-xs text-slate-700 dark:text-slate-300 print:text-gray-800">
            <span>
              Banco:{" "}
              <strong>
                {mockExam.examTypeName} ({mockExam.examTypeCode})
              </strong>
            </span>
            <span>
              Preguntas: <strong>{mockExam.questionCount}</strong>
            </span>
            <span>
              Fecha: <strong>{todayStr}</strong>
            </span>
          </div>
          {mockExam.description && (
            <p className="text-xs text-slate-600 dark:text-slate-300 print:text-gray-700 mt-2">
              {mockExam.description}
            </p>
          )}
          <p className="text-xs italic text-slate-500 dark:text-slate-400 print:text-gray-600 mt-2">
            Rellena completamente el círculo de la opción elegida en la hoja de respuestas final para poder escanearla automáticamente.
          </p>
        </header>

        <div className="space-y-6">
          {mockExam.questions?.map((q) => (
            <div key={q.position} className="break-inside-avoid">
              <div className="font-bold text-sm text-slate-900 dark:text-slate-100 print:text-black">
                <span className="mr-1">{q.position}.</span>
                <span>{q.text}</span>
              </div>

              {(q.category || getQuestionTags(q).length > 0) && (
                <div className="text-[11px] text-slate-500 dark:text-slate-400 print:text-gray-600 mt-0.5">
                  {q.category}
                  {q.category && getQuestionTags(q).length > 0 && " · "}
                  {getQuestionTags(q).length > 0 &&
                    `Tag: ${getQuestionTags(q)
                      .map((t) => `#${t}`)
                      .join(" ")}`}
                </div>
              )}

              <div className="mt-1.5 ml-4 space-y-0.5 text-xs text-slate-800 dark:text-slate-200 print:text-black">
                {q.options?.map((o) => (
                  <div key={o.letter} className="flex items-start gap-1">
                    <span className="font-bold">{o.letter})</span>
                    <span>{o.text}</span>
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>
      </div>

      {/* Single-page OMR Answer Sheet (1..210) */}
      <OmrAnswerSheet
        title={mockExam.title}
        examTypeCode={mockExam.examTypeCode}
        questionCount={mockExam.questionCount}
        questions={mockExam.questions || []}
      />
    </div>
  );
}
