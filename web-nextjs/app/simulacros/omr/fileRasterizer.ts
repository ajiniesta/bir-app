import { OmrRasterImage } from "./omrScanner";

const MAX_RASTER_DIMENSION = 2000;

async function rasterizeImageFile(file: File): Promise<OmrRasterImage> {
  const url = URL.createObjectURL(file);
  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const el = new Image();
      el.onload = () => resolve(el);
      el.onerror = () => reject(new Error("No se pudo abrir el archivo de imagen."));
      el.src = url;
    });

    const naturalW = img.naturalWidth || img.width;
    const naturalH = img.naturalHeight || img.height;
    const scale = Math.min(1, MAX_RASTER_DIMENSION / Math.max(naturalW, naturalH));
    const width = Math.max(1, Math.round(naturalW * scale));
    const height = Math.max(1, Math.round(naturalH * scale));

    const canvas = document.createElement("canvas");
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext("2d");
    if (!ctx) {
      throw new Error("El navegador no soporta renderizado en Canvas 2D.");
    }
    ctx.fillStyle = "#ffffff";
    ctx.fillRect(0, 0, width, height);
    ctx.drawImage(img, 0, 0, width, height);
    const imageData = ctx.getImageData(0, 0, width, height);
    return {
      width: imageData.width,
      height: imageData.height,
      data: imageData.data,
    };
  } finally {
    URL.revokeObjectURL(url);
  }
}

async function rasterizePdfFile(file: File): Promise<OmrRasterImage[]> {
  const pdfjs = await import("pdfjs-dist/legacy/build/pdf.mjs");
  if (typeof window !== "undefined" && pdfjs.GlobalWorkerOptions) {
    pdfjs.GlobalWorkerOptions.workerSrc = "/pdf.worker.min.mjs";
  }

  const buffer = await file.arrayBuffer();
  const loadingTask = pdfjs.getDocument({ data: new Uint8Array(buffer) });
  const pdf = await loadingTask.promise;

  if (pdf.numPages < 1) {
    throw new Error("El archivo PDF está vacío.");
  }

  // Try page 1 first; if multi-page PDF (e.g. full exam scanned/saved), also include last page as fallback candidate
  const pageNumbers =
    pdf.numPages === 1 ? [1] : [pdf.numPages, 1];

  const results: OmrRasterImage[] = [];
  for (const pageNum of pageNumbers) {
    const page = await pdf.getPage(pageNum);
    const baseViewport = page.getViewport({ scale: 1 });
    const targetScale = Math.min(
      2.6,
      MAX_RASTER_DIMENSION / Math.max(baseViewport.width, baseViewport.height)
    );
    const viewport = page.getViewport({ scale: Math.max(1.5, targetScale) });

    const canvas = document.createElement("canvas");
    canvas.width = Math.round(viewport.width);
    canvas.height = Math.round(viewport.height);
    const ctx = canvas.getContext("2d");
    if (!ctx) {
      throw new Error("El navegador no soporta renderizado en Canvas 2D.");
    }
    ctx.fillStyle = "#ffffff";
    ctx.fillRect(0, 0, canvas.width, canvas.height);

    await page.render({
      canvasContext: ctx,
      canvas,
      viewport,
    }).promise;

    const imageData = ctx.getImageData(0, 0, canvas.width, canvas.height);
    results.push({
      width: imageData.width,
      height: imageData.height,
      data: imageData.data,
    });
  }

  return results;
}

export async function rasterizeUploadedSheet(file: File): Promise<OmrRasterImage[]> {
  const isPdf =
    file.type === "application/pdf" || file.name.toLowerCase().endsWith(".pdf");

  if (isPdf) {
    return rasterizePdfFile(file);
  }
  return [await rasterizeImageFile(file)];
}
