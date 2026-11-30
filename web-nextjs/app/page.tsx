import Link from "next/link";
import { auth } from "@/auth";
import Navbar from "./components/Navbar";

export const instant = false;

interface PlatformFeature {
  title: string;
  badge: string;
  badgeClassName: string;
  description: string;
}

interface SpecialtyInfo {
  code: string;
  name: string;
  area: string;
}

const PLATFORM_FEATURES: PlatformFeature[] = [
  {
    title: "Modo libre",
    badge: "Práctica rápida",
    badgeClassName:
      "bg-blue-50 text-blue-700 border-blue-200 dark:bg-blue-900/40 dark:text-blue-300 dark:border-blue-800",
    description:
      "Configura sesiones a medida filtrando por especialidad, categoría, etiqueta y número de preguntas, con corrección y explicación al instante.",
  },
  {
    title: "Modo repaso",
    badge: "Aprendizaje continuo",
    badgeClassName:
      "bg-indigo-50 text-indigo-700 border-indigo-200 dark:bg-indigo-900/40 dark:text-indigo-300 dark:border-indigo-800",
    description:
      "Practica sin límite combinando múltiples temas y etiquetas, o repasa específicamente las preguntas que has fallado o marcado con duda.",
  },
  {
    title: "Simulacros",
    badge: "Formato oficial",
    badgeClassName:
      "bg-emerald-50 text-emerald-700 border-emerald-200 dark:bg-emerald-900/40 dark:text-emerald-300 dark:border-emerald-800",
    description:
      "Realiza exámenes completos sin pistas hasta la entrega final, consulta tu historial de intentos o genera cuadernillos imprimibles en PDF.",
  },
  {
    title: "Dudas y estadísticas",
    badge: "Seguimiento",
    badgeClassName:
      "bg-amber-50 text-amber-700 border-amber-200 dark:bg-amber-900/40 dark:text-amber-300 dark:border-amber-800",
    description:
      "Organiza tus preguntas dudosas para resolverlas más adelante, revisa tu precisión por categoría y envía propuestas de corrección.",
  },
];

const FSE_SPECIALTIES: SpecialtyInfo[] = [
  { code: "MIR", name: "Médico Interno Residente", area: "Medicina" },
  { code: "EIR", name: "Enfermero Interno Residente", area: "Enfermería" },
  { code: "BIR", name: "Biólogo Interno Residente", area: "Biología y Bioquímica" },
  { code: "FIR", name: "Farmacéutico Interno Residente", area: "Farmacia" },
  { code: "PIR", name: "Psicólogo Interno Residente", area: "Psicología" },
  { code: "QIR", name: "Químico Interno Residente", area: "Química" },
  {
    code: "RFIR",
    name: "Radiofísico Interno Residente",
    area: "Radiofísica Hospitalaria",
  },
];

export default async function LandingPage() {
  const session = await auth();
  const isAuthenticated = Boolean(session?.user);

  return (
    <div className="min-h-screen bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 flex flex-col transition-colors">
      <Navbar session={session} />

      <main className="flex-1 max-w-6xl mx-auto w-full px-4 sm:px-6 lg:px-8 py-10 space-y-10">
        {/* Hero Section */}
        <section className="bg-white dark:bg-slate-900 rounded-2xl shadow-xs border border-slate-200 dark:border-slate-800 p-8 sm:p-10">
          <h1 className="text-3xl sm:text-4xl font-extrabold text-slate-900 dark:text-white tracking-tight mb-3">
            BirApp
          </h1>
          <p className="text-lg text-slate-600 dark:text-slate-300 max-w-3xl mb-6">
            Banco de preguntas tipo test para las oposiciones MIR, EIR, BIR, FIR, PIR, QIR y RFIR.
          </p>

          <div className="flex flex-wrap gap-3">
            {isAuthenticated ? (
              <>
                <Link
                  href="/free"
                  prefetch={false}
                  className="inline-flex items-center justify-center rounded-lg bg-blue-600 px-5 py-2.5 text-sm font-medium text-white shadow-xs hover:bg-blue-700 transition-colors"
                >
                  Empezar modo libre
                </Link>
                <Link
                  href="/repaso"
                  prefetch={false}
                  className="inline-flex items-center justify-center rounded-lg bg-indigo-600 px-5 py-2.5 text-sm font-medium text-white shadow-xs hover:bg-indigo-700 transition-colors"
                >
                  Modo repaso
                </Link>
                <Link
                  href="/dudas"
                  prefetch={false}
                  className="inline-flex items-center justify-center rounded-lg bg-amber-600 px-5 py-2.5 text-sm font-medium text-white shadow-xs hover:bg-amber-700 transition-colors"
                >
                  Mis dudas
                </Link>
                <Link
                  href="/simulacros"
                  prefetch={false}
                  className="inline-flex items-center justify-center rounded-lg bg-blue-50 dark:bg-slate-800 px-5 py-2.5 text-sm font-medium text-blue-700 dark:text-blue-400 hover:bg-blue-100 dark:hover:bg-slate-700 transition-colors"
                >
                  Ver simulacros
                </Link>
                <Link
                  href="/estadisticas"
                  prefetch={false}
                  className="inline-flex items-center justify-center rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-5 py-2.5 text-sm font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors"
                >
                  Mis estadísticas
                </Link>
              </>
            ) : (
              <>
                <Link
                  href="/register"
                  className="inline-flex items-center justify-center rounded-lg bg-blue-600 px-5 py-2.5 text-sm font-medium text-white shadow-xs hover:bg-blue-700 transition-colors"
                >
                  Crear una cuenta
                </Link>
                <Link
                  href="/login"
                  className="inline-flex items-center justify-center rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-5 py-2.5 text-sm font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700 transition-colors"
                >
                  Iniciar sesión
                </Link>
              </>
            )}
          </div>
        </section>

        {/* Static Platform Study Tools */}
        <section>
          <div className="mb-6">
            <h2 className="text-2xl font-bold text-slate-900 dark:text-white">
              Herramientas de estudio
            </h2>
            <p className="text-sm text-slate-600 dark:text-slate-400 mt-1">
              Todo lo necesario para preparar tu examen oficial de Formación Sanitaria Especializada a tu ritmo.
            </p>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-6">
            {PLATFORM_FEATURES.map((feature) => (
              <div
                key={feature.title}
                className="bg-white dark:bg-slate-900 rounded-xl shadow-xs border border-slate-200 dark:border-slate-800 p-6 flex flex-col justify-between"
              >
                <div>
                  <div className="mb-3">
                    <span
                      className={`inline-flex items-center rounded-md border px-2.5 py-1 text-xs font-semibold ${feature.badgeClassName}`}
                    >
                      {feature.badge}
                    </span>
                  </div>
                  <h3 className="text-lg font-semibold text-slate-900 dark:text-white mb-2">
                    {feature.title}
                  </h3>
                  <p className="text-sm text-slate-600 dark:text-slate-400 leading-relaxed">
                    {feature.description}
                  </p>
                </div>
              </div>
            ))}
          </div>
        </section>

        {/* Static Specialties Overview */}
        <section>
          <div className="mb-6">
            <h2 className="text-2xl font-bold text-slate-900 dark:text-white">
              Especialidades disponibles
            </h2>
            <p className="text-sm text-slate-600 dark:text-slate-400 mt-1">
              Bancos organizados por convocatoria oficial según los permisos asignados a tu cuenta.
            </p>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            {FSE_SPECIALTIES.map((specialty) => (
              <div
                key={specialty.code}
                className="bg-white dark:bg-slate-900 rounded-xl shadow-xs border border-slate-200 dark:border-slate-800 p-5"
              >
                <span className="inline-flex items-center rounded-md bg-blue-50 dark:bg-blue-900/40 border border-blue-200 dark:border-blue-800 px-2.5 py-1 text-xs font-bold text-blue-700 dark:text-blue-300 mb-2.5">
                  {specialty.code}
                </span>
                <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                  {specialty.name}
                </h3>
                <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                  {specialty.area}
                </p>
              </div>
            ))}
          </div>
        </section>
      </main>
    </div>
  );
}
