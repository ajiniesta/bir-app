export const OMR_VIEWBOX_WIDTH = 1000;
export const OMR_VIEWBOX_HEIGHT = 1320;

export const OMR_MAX_QUESTIONS = 210;
export const OMR_COLUMNS = 6;
export const OMR_ROWS_PER_COLUMN = 35;

export const OMR_LETTERS = ["A", "B", "C", "D"] as const;

export const OMR_FIDUCIAL_SIZE = 36;
export const OMR_FIDUCIAL_RING_SIZE = 24;
export const OMR_FIDUCIAL_CORE_SIZE = 12;

export const OMR_FIDUCIALS = {
  tl: { x: 36, y: 36 },
  tr: { x: 964, y: 36 },
  br: { x: 964, y: 1284 },
  bl: { x: 36, y: 1284 },
} as const;

export const OMR_ORIENTATION_MARKER = {
  x: 82,
  y: 36,
  size: 16,
} as const;

export const OMR_ORIENTATION_COUNTERPARTS = [
  { x: 918, y: 36 },
  { x: 918, y: 1284 },
  { x: 82, y: 1284 },
] as const;

export const OMR_GRID = {
  left: 48,
  right: 952,
  top: 98,
  bottom: 1253,
} as const;

export const OMR_BUBBLE_RADIUS = 9.5;
export const OMR_FIRST_BUBBLE_OFFSET_X = 52;
export const OMR_BUBBLE_SPACING_X = 25;

export interface QuestionSlotGeometry {
  col: number;
  row: number;
  colWidth: number;
  rowHeight: number;
  cellX: number;
  centerY: number;
  numberX: number;
}

export function getQuestionSlot(position: number): QuestionSlotGeometry {
  const clamped = Math.max(1, Math.min(OMR_MAX_QUESTIONS, Math.trunc(position)));
  const idx = clamped - 1;
  const col = Math.floor(idx / OMR_ROWS_PER_COLUMN);
  const row = idx % OMR_ROWS_PER_COLUMN;
  const colWidth = (OMR_GRID.right - OMR_GRID.left) / OMR_COLUMNS;
  const rowHeight = (OMR_GRID.bottom - OMR_GRID.top) / OMR_ROWS_PER_COLUMN;
  const cellX = OMR_GRID.left + col * colWidth;
  const centerY = OMR_GRID.top + (row + 0.5) * rowHeight;
  const numberX = cellX + 30;

  return {
    col,
    row,
    colWidth,
    rowHeight,
    cellX,
    centerY,
    numberX,
  };
}

export function getBubbleCenter(
  position: number,
  optionIndex: number
): { cx: number; cy: number; radius: number } {
  const slot = getQuestionSlot(position);
  return {
    cx: slot.cellX + OMR_FIRST_BUBBLE_OFFSET_X + optionIndex * OMR_BUBBLE_SPACING_X,
    cy: slot.centerY,
    radius: OMR_BUBBLE_RADIUS,
  };
}
