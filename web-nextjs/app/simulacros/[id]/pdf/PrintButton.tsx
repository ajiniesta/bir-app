"use client";

export default function PrintButton() {
  function handlePrintAll() {
    document.documentElement.removeAttribute("data-print-sheet-only");
    window.print();
  }

  function handlePrintSheetOnly() {
    document.documentElement.setAttribute("data-print-sheet-only", "true");
    const cleanup = () => {
      document.documentElement.removeAttribute("data-print-sheet-only");
      window.removeEventListener("afterprint", cleanup);
    };
    window.addEventListener("afterprint", cleanup);
    window.print();
    // Fallback cleanup in case browser does not fire afterprint synchronously
    setTimeout(cleanup, 1500);
  }

  return (
    <div className="print:hidden flex flex-wrap items-center gap-2">
      <button
        type="button"
        onClick={handlePrintSheetOnly}
        className="inline-flex items-center justify-center rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 hover:bg-slate-50 dark:hover:bg-slate-700 px-3.5 py-2 text-xs font-semibold text-slate-700 dark:text-slate-200 shadow-xs transition-colors"
      >
        📄 Imprimir solo hoja de respuestas
      </button>
      <button
        type="button"
        onClick={handlePrintAll}
        className="inline-flex items-center justify-center rounded-lg bg-blue-600 hover:bg-blue-700 dark:bg-blue-500 dark:hover:bg-blue-600 px-4 py-2 text-xs font-semibold text-white shadow-xs transition-colors"
      >
        🖨️ Imprimir / Guardar en PDF
      </button>
    </div>
  );
}
