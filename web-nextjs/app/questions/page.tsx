import Link from "next/link";
import { redirect } from "next/navigation";
import { auth } from "@/auth";
import Navbar from "@/app/components/Navbar";
import QuestionsListClient from "./QuestionsListClient";
import { QuestionPageResponse, ExamType } from "./types";

export const instant = false;

interface QuestionsPageProps {
  searchParams?: Promise<{
    q?: string;
    examType?: string;
    category?: string;
    tag?: string;
    page?: string;
  }>;
}

export default async function QuestionsPage(props: QuestionsPageProps) {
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
  const isAdmin =
    user.role === "ADMIN" || Boolean(user.roles?.includes("ROLE_ADMIN"));
  const isCreator =
    user.role === "CREATOR" || Boolean(user.roles?.includes("ROLE_CREATOR"));

  if (!isAdmin && !isCreator) {
    return (
      <div className="min-h-screen bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 flex flex-col transition-colors">
        <Navbar session={session} />
        <main className="flex-1 max-w-3xl mx-auto w-full px-4 sm:px-6 lg:px-8 py-12">
          <div
            role="alert"
            className="bg-white dark:bg-slate-900 rounded-2xl shadow-xs border border-red-200 dark:border-red-900/60 p-8 text-center space-y-4"
          >
            <h1 className="text-2xl font-bold text-red-700 dark:text-red-400">Acceso denegado</h1>
            <p className="text-sm text-slate-600 dark:text-slate-400">
              Solo los usuarios con rol <strong>ADMIN</strong> o <strong>CREATOR</strong> pueden gestionar las preguntas.
            </p>
            <div>
              <Link
                href="/"
                className="inline-flex items-center justify-center rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 shadow-xs transition-colors"
              >
                Volver al inicio
              </Link>
            </div>
          </div>
        </main>
      </div>
    );
  }

  const resolvedParams = props.searchParams ? await props.searchParams : {};
  const page = resolvedParams.page ? parseInt(resolvedParams.page, 10) : 1;
  const q = resolvedParams.q || "";
  const examType = resolvedParams.examType || "";
  const category = resolvedParams.category || "";
  const tag = resolvedParams.tag || "";

  const apiBaseUrl = process.env.API_BASE_URL || "http://localhost:18080";
  const headers: Record<string, string> = {
    Accept: "application/json",
  };
  if (user.accessToken) {
    headers.Authorization = `Bearer ${user.accessToken}`;
  }

  const queryParams = new URLSearchParams({
    page: page.toString(),
    size: "20",
  });
  if (q) queryParams.set("q", q);
  if (examType) queryParams.set("examType", examType);
  if (category) queryParams.set("category", category);
  if (tag) queryParams.set("tag", tag);

  let pageData: QuestionPageResponse = {
    items: [],
    page: 1,
    size: 20,
    total: 0,
    totalPages: 0,
  };
  let examTypes: ExamType[] = [];
  let categories: string[] = [];
  let tags: string[] = [];
  let unauthorized = false;

  const [pageRes, examTypesRes, categoriesRes, tagsRes] = await Promise.all([
    fetch(`${apiBaseUrl}/api/questions/page?${queryParams.toString()}`, {
      method: "GET",
      headers,
      cache: "no-store",
    }).catch(() => null),
    fetch(`${apiBaseUrl}/api/exam-types`, {
      method: "GET",
      headers,
      cache: "no-store",
    }).catch(() => null),
    fetch(`${apiBaseUrl}/api/questions/categories`, {
      method: "GET",
      headers,
      cache: "no-store",
    }).catch(() => null),
    fetch(`${apiBaseUrl}/api/tags`, {
      method: "GET",
      headers,
      cache: "no-store",
    }).catch(() => null),
  ]);

  if (pageRes?.status === 401 || examTypesRes?.status === 401) {
    unauthorized = true;
  }

  if (unauthorized) {
    redirect("/logout");
    return null;
  }

  if (pageRes?.ok) {
    try {
      pageData = await pageRes.json();
      if (!pageData.items) pageData.items = [];
    } catch {}
  }
  if (examTypesRes?.ok) {
    try {
      examTypes = await examTypesRes.json();
    } catch {}
  }
  if (categoriesRes?.ok) {
    try {
      categories = await categoriesRes.json();
    } catch {}
  }
  if (tagsRes?.ok) {
    try {
      tags = await tagsRes.json();
    } catch {}
  }

  return (
    <div className="min-h-screen bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 flex flex-col transition-colors">
      <Navbar session={session} />
      <main className="flex-1 max-w-6xl mx-auto w-full px-4 sm:px-6 lg:px-8 py-8">
        <div className="flex flex-wrap justify-between items-center gap-4 mb-6">
          <h1 className="text-2xl font-bold text-slate-900 dark:text-white">Preguntas</h1>
          <div className="flex gap-2">
            <Link
              href="/questions/duplicates"
              className="inline-flex items-center justify-center rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-4 py-2 text-sm font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors"
            >
              Duplicadas
            </Link>
            <Link
              href="/questions/import"
              className="inline-flex items-center justify-center rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-4 py-2 text-sm font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors"
            >
              Importar
            </Link>
            <Link
              href="/questions/create"
              className="inline-flex items-center justify-center rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 shadow-xs transition-colors"
            >
              + Nueva Pregunta
            </Link>
          </div>
        </div>

        <QuestionsListClient
          key={`${q}-${examType}-${category}-${tag}-${page}`}
          initialData={pageData}
          examTypes={examTypes}
          categories={categories}
          tags={tags}
          currentQuery={{ q, examType, category, tag, page }}
          accessToken={user.accessToken}
        />
      </main>
    </div>
  );
}
