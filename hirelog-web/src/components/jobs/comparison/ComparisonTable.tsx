import type { ComparisonCell, ComparisonRow } from "../../../utils/comparison";
import type { Tone } from "../../../utils/jobCard";

const TONES: Record<Tone, string> = {
  good: "text-[#1f7f7b]",
  bad: "text-rose-700",
  plain: "text-gray-600",
};

const Cell = ({ cell }: { cell?: ComparisonCell }) => (
  <td className="px-2 py-2 align-top">
    {cell && (
      <>
        <span className="font-semibold text-gray-900">{cell.text}</span>
        {cell.note && (
          <small className="block text-xs text-gray-500">{cell.note}</small>
        )}
      </>
    )}
  </td>
);

export const ComparisonTable = ({
  rows,
  theirName,
}: {
  rows: ComparisonRow[];
  theirName: string;
}) => (
  <div className="overflow-x-auto">
    <table className="w-full min-w-[20rem] text-left text-sm">
      <thead className="border-b border-gray-200 text-xs text-gray-500">
        <tr>
          <th className="px-2 py-2" />
          <th className="px-2 py-2">우리 회사</th>
          <th className="px-2 py-2">{theirName}</th>
          <th className="px-2 py-2">차이</th>
        </tr>
      </thead>
      <tbody className="divide-y divide-gray-100">
        {rows.map((row) => (
          <tr key={row.label}>
            <th className="px-2 py-2 align-top text-xs font-medium text-gray-500">
              {row.label}
            </th>
            <Cell cell={row.mine} />
            <Cell cell={row.theirs} />
            <td
              className={`px-2 py-2 align-top font-semibold ${row.diff ? TONES[row.diff.tone] : ""}`}
            >
              {row.diff?.text}
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  </div>
);
