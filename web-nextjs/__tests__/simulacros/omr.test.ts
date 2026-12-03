import {
  OMR_VIEWBOX_WIDTH,
  OMR_VIEWBOX_HEIGHT,
  OMR_FIDUCIALS,
  OMR_FIDUCIAL_SIZE,
  OMR_ORIENTATION_MARKER,
  getBubbleCenter,
} from '@/app/simulacros/omr/omrLayout';
import {
  scanOmrSheet,
  OmrRasterImage,
  OmrQuestionSpec,
} from '@/app/simulacros/omr/omrScanner';

function createBlankImage(width: number, height: number, bg = 248): OmrRasterImage {
  const data = new Uint8ClampedArray(width * height * 4);
  for (let i = 0; i < width * height; i++) {
    data[i * 4] = bg;
    data[i * 4 + 1] = bg;
    data[i * 4 + 2] = bg;
    data[i * 4 + 3] = 255;
  }
  return { width, height, data };
}

function fillRect(
  img: OmrRasterImage,
  cx: number,
  cy: number,
  w: number,
  h: number,
  gray: number
) {
  const x0 = Math.max(0, Math.round(cx - w / 2));
  const x1 = Math.min(img.width - 1, Math.round(cx + w / 2));
  const y0 = Math.max(0, Math.round(cy - h / 2));
  const y1 = Math.min(img.height - 1, Math.round(cy + h / 2));
  for (let y = y0; y <= y1; y++) {
    for (let x = x0; x <= x1; x++) {
      const idx = (y * img.width + x) * 4;
      img.data[idx] = gray;
      img.data[idx + 1] = gray;
      img.data[idx + 2] = gray;
    }
  }
}

function drawCircle(
  img: OmrRasterImage,
  cx: number,
  cy: number,
  radius: number,
  filled: boolean,
  gray = 15
) {
  const r2 = radius * radius;
  const inner2 = (radius - 1.5) * (radius - 1.5);
  const x0 = Math.max(0, Math.floor(cx - radius - 1));
  const x1 = Math.min(img.width - 1, Math.ceil(cx + radius + 1));
  const y0 = Math.max(0, Math.floor(cy - radius - 1));
  const y1 = Math.min(img.height - 1, Math.ceil(cy + radius + 1));

  for (let y = y0; y <= y1; y++) {
    for (let x = x0; x <= x1; x++) {
      const dx = x - cx;
      const dy = y - cy;
      const d2 = dx * dx + dy * dy;
      if (filled ? d2 <= r2 : d2 <= r2 && d2 >= inner2) {
        const idx = (y * img.width + x) * 4;
        img.data[idx] = gray;
        img.data[idx + 1] = gray;
        img.data[idx + 2] = gray;
      }
    }
  }
}

function renderSyntheticCanonicalSheet(
  questions: OmrQuestionSpec[],
  markedByPosition: Record<number, string[]>
): OmrRasterImage {
  const img = createBlankImage(OMR_VIEWBOX_WIDTH, OMR_VIEWBOX_HEIGHT, 248);

  // Draw the 4 QR-like concentric corner fiducials
  for (const corner of Object.values(OMR_FIDUCIALS)) {
    fillRect(img, corner.x, corner.y, OMR_FIDUCIAL_SIZE, OMR_FIDUCIAL_SIZE, 10);
    fillRect(img, corner.x, corner.y, 24, 24, 248);
    fillRect(img, corner.x, corner.y, 12, 12, 10);
  }

  // Draw orientation marker near TL
  fillRect(
    img,
    OMR_ORIENTATION_MARKER.x,
    OMR_ORIENTATION_MARKER.y,
    OMR_ORIENTATION_MARKER.size,
    OMR_ORIENTATION_MARKER.size,
    10
  );

  // Draw bubbles ONLY for 1..N questions
  const letters = ['A', 'B', 'C', 'D'];
  for (const q of questions) {
    const marked = markedByPosition[q.position] || [];
    for (const opt of q.options) {
      const optIdx = letters.indexOf(opt);
      if (optIdx < 0) continue;
      const { cx, cy, radius } = getBubbleCenter(q.position, optIdx);
      // Unmarked outline + faint central dot simulating letter ink
      drawCircle(img, cx, cy, radius, false, 70);
      fillRect(img, cx, cy, 3, 3, 130);

      if (marked.includes(opt)) {
        drawCircle(img, cx, cy, radius * 0.82, true, 20);
      }
    }
  }

  return img;
}

function rotateImage180(src: OmrRasterImage): OmrRasterImage {
  const dst = createBlankImage(src.width, src.height, 255);
  for (let y = 0; y < src.height; y++) {
    for (let x = 0; x < src.width; x++) {
      const sIdx = (y * src.width + x) * 4;
      const dx = src.width - 1 - x;
      const dy = src.height - 1 - y;
      const dIdx = (dy * src.width + dx) * 4;
      dst.data[dIdx] = src.data[sIdx];
      dst.data[dIdx + 1] = src.data[sIdx + 1];
      dst.data[dIdx + 2] = src.data[sIdx + 2];
      dst.data[dIdx + 3] = 255;
    }
  }
  return dst;
}

function solveTestHomography(
  src: Array<{ x: number; y: number }>,
  dst: Array<{ x: number; y: number }>
): number[] {
  const M: number[][] = [];
  for (let i = 0; i < 4; i++) {
    const { x: u, y: v } = src[i];
    const { x, y } = dst[i];
    M.push([u, v, 1, 0, 0, 0, -u * x, -v * x, x]);
    M.push([0, 0, 0, u, v, 1, -u * y, -v * y, y]);
  }
  for (let col = 0; col < 8; col++) {
    let pivot = col;
    for (let row = col + 1; row < 8; row++) {
      if (Math.abs(M[row][col]) > Math.abs(M[pivot][col])) pivot = row;
    }
    [M[col], M[pivot]] = [M[pivot], M[col]];
    const div = M[col][col];
    for (let j = col; j <= 8; j++) M[col][j] /= div;
    for (let row = 0; row < 8; row++) {
      if (row !== col) {
        const f = M[row][col];
        for (let j = col; j <= 8; j++) M[row][j] -= f * M[col][j];
      }
    }
  }
  return [M[0][8], M[1][8], M[2][8], M[3][8], M[4][8], M[5][8], M[6][8], M[7][8], 1];
}

function applyPerspectiveAndLighting(src: OmrRasterImage): OmrRasterImage {
  // Simulate a smartphone photo (1200 x 1550) of a tilted flat sheet in 3D with uneven illumination
  const outW = 1200;
  const outH = 1550;
  const dst = createBlankImage(outW, outH, 215);

  const dstQuad = [
    { x: 110, y: 95 },
    { x: 1075, y: 125 },
    { x: 1095, y: 1435 },
    { x: 85, y: 1410 },
  ];
  const srcQuad = [
    { x: 0, y: 0 },
    { x: src.width - 1, y: 0 },
    { x: src.width - 1, y: src.height - 1 },
    { x: 0, y: src.height - 1 },
  ];

  // Inverse projective homography mapping camera pixel (dx, dy) -> sheet coordinate (sx, sy)
  const Hinv = solveTestHomography(dstQuad, srcQuad);

  for (let dy = 0; dy < outH; dy++) {
    for (let dx = 0; dx < outW; dx++) {
      const dIdx = (dy * outW + dx) * 4;
      const denom = Hinv[6] * dx + Hinv[7] * dy + Hinv[8];
      const sx = (Hinv[0] * dx + Hinv[1] * dy + Hinv[2]) / denom;
      const sy = (Hinv[3] * dx + Hinv[4] * dy + Hinv[5]) / denom;

      if (sx >= 0 && sx < src.width - 1 && sy >= 0 && sy < src.height - 1) {
        const x0 = Math.floor(sx);
        const y0 = Math.floor(sy);
        const fx = sx - x0;
        const fy = sy - y0;
        const i00 = (y0 * src.width + x0) * 4;
        const i10 = i00 + 4;
        const i01 = ((y0 + 1) * src.width + x0) * 4;
        const i11 = i01 + 4;
        const lum =
          src.data[i00] * (1 - fx) * (1 - fy) +
          src.data[i10] * fx * (1 - fy) +
          src.data[i01] * (1 - fx) * fy +
          src.data[i11] * fx * fy;

        const lightFactor = 1 - 0.18 * (dx / outW) - 0.1 * (dy / outH);
        const val = Math.round(lum * lightFactor);
        dst.data[dIdx] = val;
        dst.data[dIdx + 1] = val;
        dst.data[dIdx + 2] = val;
      } else {
        const shade = Math.round(225 - 45 * (dx / outW) - 35 * (dy / outH));
        dst.data[dIdx] = shade;
        dst.data[dIdx + 1] = shade;
        dst.data[dIdx + 2] = shade;
      }
    }
  }

  return dst;
}

describe('OMR Layout & Local Scanner (210 and <210 questions)', () => {
  it('reads all 210 questions accurately including blanks and double-marked ambiguous items', () => {
    const questions: OmrQuestionSpec[] = Array.from({ length: 210 }, (_, idx) => ({
      position: idx + 1,
      options: ['A', 'B', 'C', 'D'],
    }));

    const marked: Record<number, string[]> = {};
    const letters = ['A', 'B', 'C', 'D'];
    for (let pos = 1; pos <= 210; pos++) {
      if (pos === 50 || pos === 150) {
        // Leave blank
        marked[pos] = [];
      } else if (pos === 100) {
        // Double mark -> AMBIGUOUS
        marked[pos] = ['B', 'D'];
      } else {
        marked[pos] = [letters[(pos - 1) % 4]];
      }
    }

    const sheet = renderSyntheticCanonicalSheet(questions, marked);
    const warpedPhoto = applyPerspectiveAndLighting(sheet);

    const result = scanOmrSheet(warpedPhoto, questions);

    expect(result.items).toHaveLength(210);
    expect(result.answeredCount).toBe(207);
    expect(result.blankCount).toBe(2);
    expect(result.ambiguousCount).toBe(1);

    for (let pos = 1; pos <= 210; pos++) {
      const item = result.items[pos - 1];
      expect(item.position).toBe(pos);
      if (pos === 50 || pos === 150) {
        expect(item.status).toBe('BLANK');
        expect(item.selectedLetter).toBeNull();
      } else if (pos === 100) {
        expect(item.status).toBe('AMBIGUOUS');
        expect(item.candidateLetters).toEqual(expect.arrayContaining(['B', 'D']));
      } else {
        expect(item.status).toBe('ANSWERED');
        expect(item.selectedLetter).toBe(letters[(pos - 1) % 4]);
      }
    }
  });

  it('auto-rotates 180° upside-down scans using the orientation marker', () => {
    const questions: OmrQuestionSpec[] = Array.from({ length: 40 }, (_, idx) => ({
      position: idx + 1,
      options: ['A', 'B', 'C', 'D'],
    }));
    const marked: Record<number, string[]> = {
      1: ['C'],
      20: ['A'],
      40: ['D'],
    };

    const upright = renderSyntheticCanonicalSheet(questions, marked);
    const upsideDown = rotateImage180(upright);

    const result = scanOmrSheet(upsideDown, questions);

    expect(result.rotationDegrees).toBe(180);
    expect(result.items).toHaveLength(40);
    expect(result.items.find((i) => i.position === 1)?.selectedLetter).toBe('C');
    expect(result.items.find((i) => i.position === 20)?.selectedLetter).toBe('A');
    expect(result.items.find((i) => i.position === 40)?.selectedLetter).toBe('D');
  });

  it('handles exams with fewer than 210 questions (<210) and ignores doodles in the unused space', () => {
    const questions: OmrQuestionSpec[] = Array.from({ length: 15 }, (_, idx) => ({
      position: idx + 1,
      options: idx === 0 ? ['A', 'B'] : ['A', 'B', 'C', 'D'],
    }));

    const sheet = renderSyntheticCanonicalSheet(questions, {
      1: ['B'],
      15: ['D'],
    });

    // Simulate user handwriting/doodles in the empty unused area (where questions 60..180 would be)
    const unusedSlot = getBubbleCenter(120, 1);
    fillRect(sheet, unusedSlot.cx, unusedSlot.cy, 80, 60, 15);

    const result = scanOmrSheet(sheet, questions);

    expect(result.items).toHaveLength(15);
    expect(result.answeredCount).toBe(2);
    expect(result.items[0].selectedLetter).toBe('B');
    expect(result.items[14].selectedLetter).toBe('D');
    expect(result.items.every((i) => i.position <= 15)).toBe(true);
  });
});
