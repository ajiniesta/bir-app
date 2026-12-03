import {
  OMR_VIEWBOX_WIDTH,
  OMR_VIEWBOX_HEIGHT,
  OMR_COLUMNS,
  OMR_FIDUCIALS,
  OMR_FIDUCIAL_SIZE,
  OMR_FIDUCIAL_RING_SIZE,
  OMR_FIDUCIAL_CORE_SIZE,
  OMR_ORIENTATION_MARKER,
  OMR_GRID,
  OMR_LETTERS,
  OMR_FIRST_BUBBLE_OFFSET_X,
  OMR_BUBBLE_SPACING_X,
  getQuestionSlot,
  getBubbleCenter,
} from "./omrLayout";
import { MockExamQuestionSummary } from "../types";

interface OmrAnswerSheetProps {
  title: string;
  examTypeCode: string;
  questionCount: number;
  questions: MockExamQuestionSummary[];
}

function Fiducial({
  cx,
  cy,
  testId,
}: {
  cx: number;
  cy: number;
  testId: string;
}) {
  return (
    <g data-testid={testId}>
      <rect
        x={cx - OMR_FIDUCIAL_SIZE / 2}
        y={cy - OMR_FIDUCIAL_SIZE / 2}
        width={OMR_FIDUCIAL_SIZE}
        height={OMR_FIDUCIAL_SIZE}
        fill="#000000"
      />
      <rect
        x={cx - OMR_FIDUCIAL_RING_SIZE / 2}
        y={cy - OMR_FIDUCIAL_RING_SIZE / 2}
        width={OMR_FIDUCIAL_RING_SIZE}
        height={OMR_FIDUCIAL_RING_SIZE}
        fill="#ffffff"
      />
      <rect
        x={cx - OMR_FIDUCIAL_CORE_SIZE / 2}
        y={cy - OMR_FIDUCIAL_CORE_SIZE / 2}
        width={OMR_FIDUCIAL_CORE_SIZE}
        height={OMR_FIDUCIAL_CORE_SIZE}
        fill="#000000"
      />
    </g>
  );
}

export default function OmrAnswerSheet({
  title,
  examTypeCode,
  questionCount,
  questions,
}: OmrAnswerSheetProps) {
  const colWidth = (OMR_GRID.right - OMR_GRID.left) / OMR_COLUMNS;
  const activeColumns = Math.max(
    1,
    Math.min(OMR_COLUMNS, Math.ceil(questions.length / 35))
  );
  const compactTitle = title.length > 68 ? `${title.slice(0, 65)}...` : title;

  return (
    <section
      data-testid="omr-answer-sheet"
      className="omr-sheet-section mt-10 pt-6 border-t-2 border-dashed border-slate-300 dark:border-slate-700 print:mt-0 print:pt-0 print:border-t-0 break-before-page break-inside-avoid"
    >
      <div className="flex flex-wrap items-baseline justify-between gap-2 mb-2 print:mb-1">
        <div>
          <h2 className="text-lg print:text-sm font-bold text-slate-900 dark:text-white print:text-black leading-tight">
            Hoja de respuestas
          </h2>
          <p className="text-xs print:text-[10px] text-slate-600 dark:text-slate-400 print:text-gray-700">
            {title} — <strong>{examTypeCode}</strong> ({questionCount} preguntas)
          </p>
        </div>
        <p className="text-[11px] print:text-[9.5px] text-slate-600 dark:text-slate-400 print:text-gray-700">
          Rellena completamente el círculo (●) con bolígrafo negro o azul oscuro. No escribas sobre las 4 marcas de esquina.
        </p>
      </div>

      <div className="bg-white rounded-xl border border-slate-300 dark:border-slate-700 p-2 print:p-0 print:border-0 print:rounded-none">
        <svg
          data-testid="omr-svg-template"
          viewBox={`0 0 ${OMR_VIEWBOX_WIDTH} ${OMR_VIEWBOX_HEIGHT}`}
          className="w-full max-w-[188mm] max-h-[252mm] h-auto block mx-auto select-none"
          style={{
            printColorAdjust: "exact",
            WebkitPrintColorAdjust: "exact",
          }}
          role="img"
          aria-label={`Plantilla de hoja de respuestas para ${title}`}
        >
          {/* Pure white sheet background */}
          <rect
            x={0}
            y={0}
            width={OMR_VIEWBOX_WIDTH}
            height={OMR_VIEWBOX_HEIGHT}
            fill="#ffffff"
          />

          {/* Subtle outer frame inside fiducials */}
          <rect
            x={44}
            y={64}
            width={912}
            height={1196}
            fill="none"
            stroke="#cbd5e1"
            strokeWidth={1}
            rx={4}
          />

          {/* 4 Corner Fiducials */}
          <Fiducial cx={OMR_FIDUCIALS.tl.x} cy={OMR_FIDUCIALS.tl.y} testId="omr-fiducial-tl" />
          <Fiducial cx={OMR_FIDUCIALS.tr.x} cy={OMR_FIDUCIALS.tr.y} testId="omr-fiducial-tr" />
          <Fiducial cx={OMR_FIDUCIALS.br.x} cy={OMR_FIDUCIALS.br.y} testId="omr-fiducial-br" />
          <Fiducial cx={OMR_FIDUCIALS.bl.x} cy={OMR_FIDUCIALS.bl.y} testId="omr-fiducial-bl" />

          {/* Orientation Marker next to TL */}
          <rect
            data-testid="omr-orientation-marker"
            x={OMR_ORIENTATION_MARKER.x - OMR_ORIENTATION_MARKER.size / 2}
            y={OMR_ORIENTATION_MARKER.y - OMR_ORIENTATION_MARKER.size / 2}
            width={OMR_ORIENTATION_MARKER.size}
            height={OMR_ORIENTATION_MARKER.size}
            fill="#000000"
          />

          {/* Top internal metadata strip */}
          <text
            x={112}
            y={41}
            fontSize={13}
            fontWeight="700"
            fill="#0f172a"
            fontFamily="Arial, Helvetica, sans-serif"
          >
            BirApp · {examTypeCode} · {compactTitle}
          </text>
          <text
            x={934}
            y={41}
            textAnchor="end"
            fontSize={11}
            fontWeight="600"
            fill="#334155"
            fontFamily="Arial, Helvetica, sans-serif"
          >
            Preguntas: {questionCount}
          </text>

          {/* Column vertical dividers & A B C D headers for active columns */}
          {Array.from({ length: activeColumns }, (_, col) => {
            const colX = OMR_GRID.left + col * colWidth;
            return (
              <g key={`col-header-${col}`}>
                {col > 0 && (
                  <line
                    x1={colX}
                    y1={70}
                    x2={colX}
                    y2={1254}
                    stroke="#cbd5e1"
                    strokeWidth={1}
                  />
                )}
                <text
                  x={colX + 30}
                  y={87}
                  textAnchor="end"
                  fontSize={10}
                  fontWeight="700"
                  fill="#475569"
                  fontFamily="Arial, Helvetica, sans-serif"
                >
                  Nº
                </text>
                {OMR_LETTERS.map((letter, optIdx) => (
                  <text
                    key={`hdr-${col}-${letter}`}
                    x={colX + OMR_FIRST_BUBBLE_OFFSET_X + optIdx * OMR_BUBBLE_SPACING_X}
                    y={87}
                    textAnchor="middle"
                    fontSize={10}
                    fontWeight="700"
                    fill="#334155"
                    fontFamily="Arial, Helvetica, sans-serif"
                  >
                    {letter}
                  </text>
                ))}
              </g>
            );
          })}

          <line
            x1={44}
            y1={93}
            x2={956}
            y2={93}
            stroke="#94a3b8"
            strokeWidth={1}
          />

          {/* Strictly render ONLY questions 1..N present in the mock exam */}
          {questions.map((q) => {
            const slot = getQuestionSlot(q.position);
            const optionLetters = new Set(
              (q.options || []).map((o) => o.letter.trim().toUpperCase())
            );
            const isReserveStart = q.position === 201;
            const isGroupEnd = q.position % 5 === 0 && slot.row < 34;

            return (
              <g key={q.position} data-testid={`omr-row-${q.position}`}>
                {isReserveStart && (
                  <line
                    x1={slot.cellX + 4}
                    y1={slot.centerY - slot.rowHeight / 2}
                    x2={slot.cellX + slot.colWidth - 4}
                    y2={slot.centerY - slot.rowHeight / 2}
                    stroke="#0f172a"
                    strokeWidth={1.6}
                    strokeDasharray="3 2"
                  />
                )}

                {isGroupEnd && (
                  <line
                    x1={slot.cellX + 6}
                    y1={slot.centerY + slot.rowHeight / 2}
                    x2={slot.cellX + slot.colWidth - 6}
                    y2={slot.centerY + slot.rowHeight / 2}
                    stroke="#e2e8f0"
                    strokeWidth={0.9}
                  />
                )}

                <text
                  x={slot.numberX}
                  y={slot.centerY + 4}
                  textAnchor="end"
                  fontSize={11.5}
                  fontWeight={q.position > 200 ? "800" : "700"}
                  fill="#0f172a"
                  fontFamily="Arial, Helvetica, sans-serif"
                >
                  {q.position}
                </text>

                {OMR_LETTERS.map((letter, optIdx) => {
                  if (!optionLetters.has(letter)) {
                    return null;
                  }
                  const { cx, cy, radius } = getBubbleCenter(q.position, optIdx);
                  return (
                    <g key={`${q.position}-${letter}`}>
                      <circle
                        cx={cx}
                        cy={cy}
                        r={radius}
                        fill="#ffffff"
                        stroke="#1e293b"
                        strokeWidth={1.35}
                      />
                      <text
                        x={cx}
                        y={cy + 3.2}
                        textAnchor="middle"
                        fontSize={8.5}
                        fontWeight="600"
                        fill="#94a3b8"
                        fontFamily="Arial, Helvetica, sans-serif"
                      >
                        {letter}
                      </text>
                    </g>
                  );
                })}
              </g>
            );
          })}

          {questionCount > 200 && (
            <text
              x={OMR_GRID.right - 8}
              y={1273}
              textAnchor="end"
              fontSize={9.5}
              fontStyle="italic"
              fill="#475569"
              fontFamily="Arial, Helvetica, sans-serif"
            >
              Preguntas 201–{questionCount}: Reserva
            </text>
          )}
        </svg>
      </div>
    </section>
  );
}
