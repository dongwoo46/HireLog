import { useState } from "react";
import type { HiringStage, HiringStageResult } from "../../types/jobSummary";
import {
  HIRING_STAGE_LABELS,
  HIRING_STAGE_RESULT_LABELS,
} from "../../types/jobSummary";

const RESULTS: HiringStageResult[] = ["PASSED", "FAILED", "PENDING"];

interface SelectProps<T extends string> {
  label: string;
  allLabel: string;
  value?: T;
  options: [T, string][];
  onChange: (value?: T) => void;
}

const Select = <T extends string>({
  label,
  allLabel,
  value,
  options,
  onChange,
}: SelectProps<T>) => (
  <label className="block space-y-2 text-sm font-semibold text-gray-700">
    {label}
    <select
      value={value || ""}
      onChange={(e) => onChange((e.target.value || undefined) as T | undefined)}
      className="w-full rounded-lg border border-gray-200 bg-white px-3 py-2.5 text-sm font-normal outline-none focus:border-[#3FB6B2]"
    >
      <option value="">{allLabel}</option>
      {options.map(([option, optionLabel]) => (
        <option key={option} value={option}>
          {optionLabel}
        </option>
      ))}
    </select>
  </label>
);

interface Props {
  stage?: HiringStage;
  result?: HiringStageResult;
  onApply: (stage?: HiringStage, result?: HiringStageResult) => void;
}

/** 지원한 공고의 단계와 결과 조건. 적용을 눌러야 반영 */
export const MyJobsStageFilter = ({ stage, result, onApply }: Props) => {
  const [draftStage, setDraftStage] = useState(stage);
  const [draftResult, setDraftResult] = useState(result);
  return (
    <div className="space-y-5">
      <Select
        label="Stage"
        allLabel="전체 단계"
        value={draftStage}
        options={Object.entries(HIRING_STAGE_LABELS) as [HiringStage, string][]}
        onChange={setDraftStage}
      />
      <Select
        label="상태"
        allLabel="전체 상태"
        value={draftResult}
        options={RESULTS.map((value) => [
          value,
          HIRING_STAGE_RESULT_LABELS[value],
        ])}
        onChange={setDraftResult}
      />
      <div className="flex items-center justify-between pt-2">
        <button
          type="button"
          onClick={() => onApply()}
          className="text-sm font-semibold text-gray-400 transition hover:text-rose-400"
        >
          초기화
        </button>
        <button
          type="button"
          onClick={() => onApply(draftStage, draftResult)}
          className="rounded-lg bg-[#3FB6B2] px-4 py-2 text-sm font-semibold text-white transition hover:bg-[#35a09d]"
        >
          적용
        </button>
      </div>
    </div>
  );
};
