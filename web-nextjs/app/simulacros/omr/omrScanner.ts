import {
  OMR_VIEWBOX_WIDTH,
  OMR_VIEWBOX_HEIGHT,
  OMR_FIDUCIALS,
  OMR_FIDUCIAL_SIZE,
  OMR_ORIENTATION_MARKER,
  OMR_ORIENTATION_COUNTERPARTS,
  OMR_LETTERS,
  getBubbleCenter,
} from "./omrLayout";

export interface OmrRasterImage {
  width: number;
  height: number;
  data: Uint8ClampedArray;
}

export interface OmrQuestionSpec {
  position: number;
  options: string[];
}

export type OmrItemStatus = "ANSWERED" | "BLANK" | "AMBIGUOUS";

export interface OmrDetectedItem {
  position: number;
  status: OmrItemStatus;
  selectedLetter: string | null;
  candidateLetters: string[];
  scores: Record<string, number>;
}

export interface OmrScanResult {
  items: OmrDetectedItem[];
  answeredCount: number;
  blankCount: number;
  ambiguousCount: number;
  rotationDegrees: 0 | 90 | 180 | 270;
  warpedImage: OmrRasterImage;
}

interface Point2D {
  x: number;
  y: number;
}

function buildGrayAndIntegrals(image: OmrRasterImage) {
  const { width: W, height: H, data } = image;
  const gray = new Uint8Array(W * H);
  const stride = W + 1;
  const grayIntegral = new Float64Array(stride * (H + 1));

  for (let y = 0; y < H; y++) {
    let rowSum = 0;
    const rowOff = y * W;
    const intOff = (y + 1) * stride;
    const prevIntOff = y * stride;
    for (let x = 0; x < W; x++) {
      const idx = (rowOff + x) * 4;
      const lum = (77 * data[idx] + 150 * data[idx + 1] + 29 * data[idx + 2]) >> 8;
      gray[rowOff + x] = lum;
      rowSum += lum;
      grayIntegral[intOff + x + 1] = grayIntegral[prevIntOff + x + 1] + rowSum;
    }
  }

  const winR = Math.max(10, Math.round(Math.min(W, H) / 26));
  const dark = new Uint8Array(W * H);
  const darkIntegral = new Int32Array(stride * (H + 1));

  for (let y = 0; y < H; y++) {
    const y0 = Math.max(0, y - winR);
    const y1 = Math.min(H - 1, y + winR);
    const hSpan = y1 - y0 + 1;
    let darkRowSum = 0;
    const rowOff = y * W;
    const intOff = (y + 1) * stride;
    const prevIntOff = y * stride;

    for (let x = 0; x < W; x++) {
      const x0 = Math.max(0, x - winR);
      const x1 = Math.min(W - 1, x + winR);
      const area = (x1 - x0 + 1) * hSpan;
      const sum =
        grayIntegral[(y1 + 1) * stride + (x1 + 1)] -
        grayIntegral[y0 * stride + (x1 + 1)] -
        grayIntegral[(y1 + 1) * stride + x0] +
        grayIntegral[y0 * stride + x0];
      const localMean = sum / area;
      const lum = gray[rowOff + x];
      const isDark = lum < localMean * 0.84 && lum < 215 ? 1 : 0;
      dark[rowOff + x] = isDark;
      darkRowSum += isDark;
      darkIntegral[intOff + x + 1] = darkIntegral[prevIntOff + x + 1] + darkRowSum;
    }
  }

  function darkSum(x0: number, y0: number, x1: number, y1: number): number {
    const cx0 = Math.max(0, Math.min(W - 1, Math.round(x0)));
    const cy0 = Math.max(0, Math.min(H - 1, Math.round(y0)));
    const cx1 = Math.max(cx0, Math.min(W - 1, Math.round(x1)));
    const cy1 = Math.max(cy0, Math.min(H - 1, Math.round(y1)));
    return (
      darkIntegral[(cy1 + 1) * stride + (cx1 + 1)] -
      darkIntegral[cy0 * stride + (cx1 + 1)] -
      darkIntegral[(cy1 + 1) * stride + cx0] +
      darkIntegral[cy0 * stride + cx0]
    );
  }

  function rectArea(x0: number, y0: number, x1: number, y1: number): number {
    const cx0 = Math.max(0, Math.min(W - 1, Math.round(x0)));
    const cy0 = Math.max(0, Math.min(H - 1, Math.round(y0)));
    const cx1 = Math.max(cx0, Math.min(W - 1, Math.round(x1)));
    const cy1 = Math.max(cy0, Math.min(H - 1, Math.round(y1)));
    return Math.max(1, (cx1 - cx0 + 1) * (cy1 - cy0 + 1));
  }

  return { gray, dark, darkSum, rectArea };
}

function detectFiducialInQuadrant(
  W: number,
  H: number,
  dark: Uint8Array,
  darkSum: (x0: number, y0: number, x1: number, y1: number) => number,
  rectArea: (x0: number, y0: number, x1: number, y1: number) => number,
  qx0: number,
  qy0: number,
  qx1: number,
  qy1: number
): Point2D {
  const baseScale = Math.min(W, H) / OMR_VIEWBOX_WIDTH;
  const estSize = Math.max(12, OMR_FIDUCIAL_SIZE * baseScale);
  const candidateSizes = [
    estSize * 0.65,
    estSize * 0.82,
    estSize,
    estSize * 1.18,
    estSize * 1.38,
  ];

  let bestScore = -Infinity;
  let bestX = (qx0 + qx1) / 2;
  let bestY = (qy0 + qy1) / 2;
  let bestSize = estSize;

  function scoreAt(cx: number, cy: number, s: number): number {
    const rCore = Math.max(2, s / 6);
    const rMid = Math.max(rCore + 1, s / 3);
    const rOut = Math.max(rMid + 1, s / 2);
    const rQuiet = Math.max(rOut + 2, s * 0.72);

    if (
      cx - rQuiet < 1 ||
      cy - rQuiet < 1 ||
      cx + rQuiet >= W - 1 ||
      cy + rQuiet >= H - 1
    ) {
      return -Infinity;
    }

    const coreCount = darkSum(cx - rCore, cy - rCore, cx + rCore, cy + rCore);
    const coreArea = rectArea(cx - rCore, cy - rCore, cx + rCore, cy + rCore);

    const midCount = darkSum(cx - rMid, cy - rMid, cx + rMid, cy + rMid);
    const midArea = rectArea(cx - rMid, cy - rMid, cx + rMid, cy + rMid);

    const outCount = darkSum(cx - rOut, cy - rOut, cx + rOut, cy + rOut);
    const outArea = rectArea(cx - rOut, cy - rOut, cx + rOut, cy + rOut);

    const quietCount = darkSum(cx - rQuiet, cy - rQuiet, cx + rQuiet, cy + rQuiet);
    const quietArea = rectArea(cx - rQuiet, cy - rQuiet, cx + rQuiet, cy + rQuiet);

    const coreDark = coreCount / coreArea;
    const ringDark = (midCount - coreCount) / Math.max(1, midArea - coreArea);
    const outerDark = (outCount - midCount) / Math.max(1, outArea - midArea);
    const quietDark = (quietCount - outCount) / Math.max(1, quietArea - outArea);

    if (coreDark < 0.45 || outerDark < 0.35 || quietDark > 0.45) {
      return -Infinity;
    }

    return coreDark * 1.1 + outerDark * 1.0 - ringDark * 1.1 - quietDark * 0.9;
  }

  const step = Math.max(2, Math.round(estSize / 10));
  for (const s of candidateSizes) {
    const margin = Math.ceil(s * 0.75) + 1;
    const startY = Math.max(margin, Math.floor(qy0));
    const endY = Math.min(H - 1 - margin, Math.ceil(qy1));
    const startX = Math.max(margin, Math.floor(qx0));
    const endX = Math.min(W - 1 - margin, Math.ceil(qx1));

    for (let y = startY; y <= endY; y += step) {
      for (let x = startX; x <= endX; x += step) {
        const sc = scoreAt(x, y, s);
        if (sc > bestScore) {
          bestScore = sc;
          bestX = x;
          bestY = y;
          bestSize = s;
        }
      }
    }
  }

  if (bestScore < 0.55) {
    throw new Error(
      "No se han detectado las 4 marcas de esquina de la hoja de respuestas. Asegúrate de que la hoja completa y sus 4 esquinas son visibles."
    );
  }

  // Fine pixel search around peak
  const fineRadius = step + 2;
  for (let dy = -fineRadius; dy <= fineRadius; dy++) {
    for (let dx = -fineRadius; dx <= fineRadius; dx++) {
      const sc = scoreAt(bestX + dx, bestY + dy, bestSize);
      if (sc > bestScore) {
        bestScore = sc;
        bestX = bestX + dx;
        bestY = bestY + dy;
      }
    }
  }

  // Sub-pixel centroid strictly inside the white moat (inner 12x12 core) so surrounding ink/edges never bias the center
  const coreHalf = Math.max(3, Math.round(bestSize * 0.26));
  let sumX = 0;
  let sumY = 0;
  let count = 0;
  for (let y = Math.max(0, bestY - coreHalf); y <= Math.min(H - 1, bestY + coreHalf); y++) {
    for (let x = Math.max(0, bestX - coreHalf); x <= Math.min(W - 1, bestX + coreHalf); x++) {
      if (dark[y * W + x]) {
        sumX += x;
        sumY += y;
        count++;
      }
    }
  }

  if (count > 0) {
    return { x: sumX / count, y: sumY / count };
  }
  return { x: bestX, y: bestY };
}

/**
 * Solves the 3x3 perspective homography matrix H mapping canonical (u, v) -> image (x, y)
 * from 4 point correspondences.
 */
function solveHomography(src: Point2D[], dst: Point2D[]): number[] {
  // 8x9 augmented matrix for A * h = b, with h[8] = 1
  const M: number[][] = [];
  for (let i = 0; i < 4; i++) {
    const u = src[i].x;
    const v = src[i].y;
    const x = dst[i].x;
    const y = dst[i].y;
    M.push([u, v, 1, 0, 0, 0, -u * x, -v * x, x]);
    M.push([0, 0, 0, u, v, 1, -u * y, -v * y, y]);
  }

  // Gaussian elimination with partial pivoting
  for (let col = 0; col < 8; col++) {
    let pivot = col;
    for (let row = col + 1; row < 8; row++) {
      if (Math.abs(M[row][col]) > Math.abs(M[pivot][col])) {
        pivot = row;
      }
    }
    [M[col], M[pivot]] = [M[pivot], M[col]];

    const div = M[col][col];
    if (Math.abs(div) < 1e-12) {
      throw new Error("Geometría inválida en las marcas de esquina de la hoja.");
    }
    for (let j = col; j <= 8; j++) {
      M[col][j] /= div;
    }
    for (let row = 0; row < 8; row++) {
      if (row !== col) {
        const factor = M[row][col];
        for (let j = col; j <= 8; j++) {
          M[row][j] -= factor * M[col][j];
        }
      }
    }
  }

  return [
    M[0][8], M[1][8], M[2][8],
    M[3][8], M[4][8], M[5][8],
    M[6][8], M[7][8], 1,
  ];
}

function projectPoint(H: number[], u: number, v: number): Point2D {
  const denom = H[6] * u + H[7] * v + H[8];
  return {
    x: (H[0] * u + H[1] * v + H[2]) / denom,
    y: (H[3] * u + H[4] * v + H[5]) / denom,
  };
}

function samplePatchDarkness(
  dark: Uint8Array,
  W: number,
  H: number,
  Hmat: number[],
  cu: number,
  cv: number,
  halfSize: number
): number {
  let darkCount = 0;
  let total = 0;
  for (let dv = -halfSize; dv <= halfSize; dv += 1.5) {
    for (let du = -halfSize; du <= halfSize; du += 1.5) {
      const pt = projectPoint(Hmat, cu + du, cv + dv);
      const ix = Math.round(pt.x);
      const iy = Math.round(pt.y);
      if (ix >= 0 && ix < W && iy >= 0 && iy < H) {
        darkCount += dark[iy * W + ix];
        total++;
      }
    }
  }
  return total > 0 ? darkCount / total : 0;
}

function warpToCanonical(image: OmrRasterImage, H: number[]): OmrRasterImage {
  const outW = OMR_VIEWBOX_WIDTH;
  const outH = OMR_VIEWBOX_HEIGHT;
  const outData = new Uint8ClampedArray(outW * outH * 4);
  const { width: srcW, height: srcH, data: srcData } = image;

  for (let v = 0; v < outH; v++) {
    for (let u = 0; u < outW; u++) {
      const denom = H[6] * u + H[7] * v + H[8];
      const sx = (H[0] * u + H[1] * v + H[2]) / denom;
      const sy = (H[3] * u + H[4] * v + H[5]) / denom;

      const x0 = Math.floor(sx);
      const y0 = Math.floor(sy);
      const dIdx = (v * outW + u) * 4;

      if (x0 >= 0 && x0 < srcW - 1 && y0 >= 0 && y0 < srcH - 1) {
        const fx = sx - x0;
        const fy = sy - y0;
        const w00 = (1 - fx) * (1 - fy);
        const w10 = fx * (1 - fy);
        const w01 = (1 - fx) * fy;
        const w11 = fx * fy;

        const i00 = (y0 * srcW + x0) * 4;
        const i10 = i00 + 4;
        const i01 = ((y0 + 1) * srcW + x0) * 4;
        const i11 = i01 + 4;

        outData[dIdx] = Math.round(
          srcData[i00] * w00 + srcData[i10] * w10 + srcData[i01] * w01 + srcData[i11] * w11
        );
        outData[dIdx + 1] = Math.round(
          srcData[i00 + 1] * w00 + srcData[i10 + 1] * w10 + srcData[i01 + 1] * w01 + srcData[i11 + 1] * w11
        );
        outData[dIdx + 2] = Math.round(
          srcData[i00 + 2] * w00 + srcData[i10 + 2] * w10 + srcData[i01 + 2] * w01 + srcData[i11 + 2] * w11
        );
        outData[dIdx + 3] = 255;
      } else {
        outData[dIdx] = 255;
        outData[dIdx + 1] = 255;
        outData[dIdx + 2] = 255;
        outData[dIdx + 3] = 255;
      }
    }
  }

  return { width: outW, height: outH, data: outData };
}

export function scanOmrSheet(
  image: OmrRasterImage,
  questions: OmrQuestionSpec[]
): OmrScanResult {
  const { width: W, height: H } = image;
  if (W < 200 || H < 200) {
    throw new Error("La resolución de la imagen es demasiado baja para leer la hoja de respuestas.");
  }

  const { dark, darkSum, rectArea } = buildGrayAndIntegrals(image);

  // Detect 4 corner fiducials in image quadrants (imgTL, imgTR, imgBR, imgBL)
  const imgTL = detectFiducialInQuadrant(W, H, dark, darkSum, rectArea, 0, 0, W * 0.45, H * 0.45);
  const imgTR = detectFiducialInQuadrant(W, H, dark, darkSum, rectArea, W * 0.55, 0, W - 1, H * 0.45);
  const imgBR = detectFiducialInQuadrant(W, H, dark, darkSum, rectArea, W * 0.55, H * 0.55, W - 1, H - 1);
  const imgBL = detectFiducialInQuadrant(W, H, dark, darkSum, rectArea, 0, H * 0.55, W * 0.45, H - 1);

  const detectedClockwise = [imgTL, imgTR, imgBR, imgBL];
  const canonicalSrc: Point2D[] = [
    OMR_FIDUCIALS.tl,
    OMR_FIDUCIALS.tr,
    OMR_FIDUCIALS.br,
    OMR_FIDUCIALS.bl,
  ];
  const rotationAngles: Array<0 | 90 | 180 | 270> = [0, 90, 180, 270];

  let bestH: number[] | null = null;
  let bestOrientContrast = -Infinity;
  let bestRotation: 0 | 90 | 180 | 270 = 0;

  for (let shift = 0; shift < 4; shift++) {
    const candidateDst = [
      detectedClockwise[shift],
      detectedClockwise[(shift + 1) % 4],
      detectedClockwise[(shift + 2) % 4],
      detectedClockwise[(shift + 3) % 4],
    ];
    try {
      const Hcand = solveHomography(canonicalSrc, candidateDst);
      const markerDark = samplePatchDarkness(
        dark,
        W,
        H,
        Hcand,
        OMR_ORIENTATION_MARKER.x,
        OMR_ORIENTATION_MARKER.y,
        5
      );
      const othersDark =
        OMR_ORIENTATION_COUNTERPARTS.reduce(
          (acc, pt) => acc + samplePatchDarkness(dark, W, H, Hcand, pt.x, pt.y, 5),
          0
        ) / OMR_ORIENTATION_COUNTERPARTS.length;

      const contrast = markerDark - othersDark;
      if (contrast > bestOrientContrast) {
        bestOrientContrast = contrast;
        bestH = Hcand;
        bestRotation = rotationAngles[shift];
      }
    } catch {
      // Skip degenerate permutation
    }
  }

  if (!bestH) {
    throw new Error("No se pudo alinear la perspectiva de la hoja de respuestas.");
  }

  const warpedImage = warpToCanonical(image, bestH);
  const { dark: warpedDark } = buildGrayAndIntegrals(warpedImage);

  const items: OmrDetectedItem[] = [];
  let answeredCount = 0;
  let blankCount = 0;
  let ambiguousCount = 0;

  const MIN_FILL_THRESHOLD = 0.25;
  const MIN_MARGIN_OVER_SECOND = 0.12;

  for (const q of questions) {
    const scores: Record<string, number> = {};
    const validOptions = q.options.map((o) => o.trim().toUpperCase());

    for (const letter of validOptions) {
      const optIdx = OMR_LETTERS.indexOf(letter as (typeof OMR_LETTERS)[number]);
      if (optIdx < 0) continue;

      const { cx, cy, radius } = getBubbleCenter(q.position, optIdx);
      // Sample strictly inside the printed circle ring (0.76 * radius)
      const innerR = radius * 0.76;
      const innerR2 = innerR * innerR;
      const x0 = Math.max(0, Math.floor(cx - innerR));
      const x1 = Math.min(OMR_VIEWBOX_WIDTH - 1, Math.ceil(cx + innerR));
      const y0 = Math.max(0, Math.floor(cy - innerR));
      const y1 = Math.min(OMR_VIEWBOX_HEIGHT - 1, Math.ceil(cy + innerR));

      let darkPx = 0;
      let totalPx = 0;
      for (let y = y0; y <= y1; y++) {
        for (let x = x0; x <= x1; x++) {
          const dx = x - cx;
          const dy = y - cy;
          if (dx * dx + dy * dy <= innerR2) {
            darkPx += warpedDark[y * OMR_VIEWBOX_WIDTH + x];
            totalPx++;
          }
        }
      }
      scores[letter] = totalPx > 0 ? darkPx / totalPx : 0;
    }

    const sorted = Object.entries(scores).sort((a, b) => b[1] - a[1]);
    const best = sorted[0];
    const second = sorted[1];

    if (!best || best[1] < MIN_FILL_THRESHOLD) {
      blankCount++;
      items.push({
        position: q.position,
        status: "BLANK",
        selectedLetter: null,
        candidateLetters: [],
        scores,
      });
      continue;
    }

    const secondScore = second ? second[1] : 0;
    const closeCandidates = sorted
      .filter(([, sc]) => sc >= MIN_FILL_THRESHOLD && best[1] - sc < MIN_MARGIN_OVER_SECOND)
      .map(([letter]) => letter);

    if (closeCandidates.length === 1 && best[1] - secondScore >= MIN_MARGIN_OVER_SECOND) {
      answeredCount++;
      items.push({
        position: q.position,
        status: "ANSWERED",
        selectedLetter: best[0],
        candidateLetters: [best[0]],
        scores,
      });
    } else {
      ambiguousCount++;
      items.push({
        position: q.position,
        status: "AMBIGUOUS",
        selectedLetter: null,
        candidateLetters: closeCandidates,
        scores,
      });
    }
  }

  return {
    items,
    answeredCount,
    blankCount,
    ambiguousCount,
    rotationDegrees: bestRotation,
    warpedImage,
  };
}
