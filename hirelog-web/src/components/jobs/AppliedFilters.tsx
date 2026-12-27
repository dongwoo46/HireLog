import { TbX } from "react-icons/tb";
import type { JobSummarySearchReq } from "../../types/jobSummary";
import { appliedFilters, clearFilters } from "./filterLabels";

interface Props {
  req: JobSummarySearchReq;
  onChange: (req: JobSummarySearchReq) => void;
}

/** 걸려 있는 조건. 하나씩 또는 모두 지움 */
export const AppliedFilters = ({ req, onChange }: Props) => {
  const filters = appliedFilters(req);
  if (filters.length === 0) return null;
  return (
    <div className="flex flex-wrap items-center gap-1.5">
      {filters.map(({ key, label, next }) => (
        <button
          key={key}
          type="button"
          aria-label={`${label} 조건 지우기`}
          onClick={() => onChange(next)}
          className="inline-flex min-h-7 items-center gap-1 rounded-full bg-[#3FB6B2]/10 px-2.5 text-xs font-semibold text-[#1f7f7b]"
        >
          {label}
          <TbX size={13} />
        </button>
      ))}
      <button
        type="button"
        onClick={() => onChange(clearFilters(req))}
        className="min-h-7 px-1 text-xs text-gray-500 underline"
      >
        모두 지우기
      </button>
    </div>
  );
};
