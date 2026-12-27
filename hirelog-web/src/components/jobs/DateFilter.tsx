import type { JobSummarySearchReq } from "../../types/jobSummary";
import { ToggleChip } from "../common/ToggleChip";

const PERIODS = [
  [1, "오늘"],
  [3, "3일"],
  [7, "7일"],
  [30, "30일"],
] as const;

interface Props {
  req: JobSummarySearchReq;
  onChange: (req: JobSummarySearchReq) => void;
}

const pad = (value: number) => String(value).padStart(2, "0");

/** 오늘을 포함해 days 일 전의 날짜. yyyy-MM-dd */
const startOf = (days: number) => {
  const date = new Date();
  date.setDate(date.getDate() - days + 1);
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
};

export const DateFilter = ({ req, onChange }: Props) => (
  <>
    {PERIODS.map(([days, label]) => {
      const from = startOf(days);
      const selected = req.createdFrom === from && !req.createdTo;
      return (
        <ToggleChip
          key={days}
          selected={selected}
          onClick={() =>
            onChange({
              ...req,
              createdFrom: selected ? undefined : from,
              createdTo: undefined,
            })
          }
        >
          {label}
        </ToggleChip>
      );
    })}
    <div className="mt-1 flex w-full flex-col gap-1.5">
      {(["createdFrom", "createdTo"] as const).map((field) => (
        <input
          key={field}
          type="date"
          aria-label={field === "createdFrom" ? "등록일 시작" : "등록일 끝"}
          value={req[field] ?? ""}
          onChange={(e) =>
            onChange({ ...req, [field]: e.target.value || undefined })
          }
          className="h-9 w-full rounded-lg border border-gray-200 px-2.5 text-xs text-gray-700 outline-none focus:border-[#3FB6B2]"
        />
      ))}
    </div>
  </>
);
