import type { ComparisonCell, ComparisonRow } from "../../../utils/comparison";
import type { Tone } from "../../../utils/jobCard";

const TONES: Record<Tone, string> = {
  good: "bg-[#3FB6B2]/10 text-[#1f7f7b]",
  bad: "bg-rose-50 text-rose-700",
  plain: "bg-gray-100 text-gray-600",
};

/** 항목마다 우리 값, 가운데 차이, 공고 회사 값 */
const COLUMNS =
  "grid grid-cols-[1fr_6rem_1fr] gap-2 sm:grid-cols-[1fr_9rem_1fr]";

const Cell = ({ cell, align }: { cell?: ComparisonCell; align: string }) => (
  <div className={`min-w-0 break-words ${align}`}>
    <span className="font-semibold text-gray-900">{cell?.text ?? "-"}</span>
    {cell?.note && (
      <small className="block text-[11px] text-gray-500 sm:text-xs">
        {cell.note}
      </small>
    )}
  </div>
);

const Row = ({ row }: { row: ComparisonRow }) => (
  <li className={`${COLUMNS} items-center py-2.5 text-sm`}>
    <Cell cell={row.mine} align="text-right" />
    <div className="flex min-w-0 flex-col items-center gap-1 text-center">
      <span className="text-xs text-gray-500">{row.label}</span>
      {row.diff && (
        <span
          className={`rounded-lg px-2 py-0.5 text-[13px] font-bold ${TONES[row.diff.tone]}`}
        >
          {row.diff.text}
          {row.diff.note && (
            <small className="block text-xs font-semibold">
              {row.diff.note}
            </small>
          )}
        </span>
      )}
    </div>
    <Cell cell={row.theirs} align="text-left" />
  </li>
);

export const ComparisonTable = ({
  rows,
  theirName,
}: {
  rows: ComparisonRow[];
  theirName: string;
}) => (
  <div>
    <div
      className={`${COLUMNS} border-b border-gray-200 pb-2 text-sm font-bold text-gray-900`}
    >
      <span className="text-right">우리 회사</span>
      <span className="text-center text-xs font-medium text-gray-500">
        차이
      </span>
      <span className="min-w-0 break-words">{theirName}</span>
    </div>
    {[...new Set(rows.map((row) => row.group))].map((group) => (
      <section key={group}>
        <h4 className="mt-4 text-center text-xs font-bold text-gray-400">
          {group}
        </h4>
        <ul className="divide-y divide-gray-100">
          {rows
            .filter((row) => row.group === group)
            .map((row) => (
              <Row key={row.label} row={row} />
            ))}
        </ul>
      </section>
    ))}
    <p className="mt-2 text-xs text-gray-500">
      차이는 공고 회사가 우리 회사보다 얼마나 큰지예요.
    </p>
  </div>
);
