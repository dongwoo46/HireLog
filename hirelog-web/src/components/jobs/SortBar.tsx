import type { ReactNode } from "react";
import type { JobSummarySearchReq } from "../../types/jobSummary";
import {
  RECOMMEND_CATEGORIES,
  type RecommendCategory,
} from "../../types/recommendation";
import {
  DEADLINE_SORT,
  defaultSort,
  JOB_GROUPS,
  LATEST_SORT,
  RECOMMEND_LEVELS,
  RECOMMENDED_SORT,
  RELEVANCE_SORT,
  toggled,
  usedSort,
  withJobGroup,
  withSort,
} from "../../utils/jobSearchFilter";
import { CATEGORY_LABELS, LEVEL_LABELS } from "../../utils/recommendation";
import { ToggleChip } from "../common/ToggleChip";
import { JOB_GROUP_LABELS } from "./filterLabels";
import { InlineSelect } from "./InlineSelect";

const MAIN_SORTS = [
  { value: RECOMMENDED_SORT, label: "추천" },
  { value: LATEST_SORT, label: "최신" },
  { value: DEADLINE_SORT, label: "마감 임박" },
];
const OTHER_SORTS = [
  { value: "SAVE_COUNT_DESC", label: "북마크순" },
  { value: "CREATED_AT_ASC", label: "오래된순" },
];
const CATEGORY_OPTIONS = RECOMMEND_CATEGORIES.map((value) => ({
  value,
  label: CATEGORY_LABELS[value],
}));

interface Props {
  req: JobSummarySearchReq;
  onChange: (req: JobSummarySearchReq) => void;
}

interface SegmentProps {
  isSelected: boolean;
  onClick: () => void;
  children: ReactNode;
}

const Segment = ({ isSelected, onClick, children }: SegmentProps) => (
  <button
    type="button"
    aria-pressed={isSelected}
    onClick={onClick}
    className={`min-h-9 whitespace-nowrap rounded-lg px-3 text-sm font-bold transition-colors ${
      isSelected ? "bg-[#1f7f7b] text-white" : "text-gray-600 hover:bg-gray-100"
    }`}
  >
    {children}
  </button>
);

/** 목록의 순서. 자주 쓰는 셋은 단추로 */
export const SortBar = ({ req, onChange }: Props) => {
  const sort = usedSort(req);
  const mainSorts = req.keyword
    ? [{ value: RELEVANCE_SORT, label: "관련도순" }, ...MAIN_SORTS]
    : MAIN_SORTS;
  return (
    <>
      <div
        role="group"
        aria-label="정렬"
        className="flex rounded-xl border border-gray-200 bg-white p-0.5"
      >
        {mainSorts.map(({ value, label }) => (
          <Segment
            key={value}
            isSelected={sort === value}
            onClick={() => onChange(withSort(req, value))}
          >
            {label}
          </Segment>
        ))}
      </div>
      <InlineSelect
        label="그 밖의 정렬"
        allLabel="그 밖의 정렬"
        options={OTHER_SORTS}
        value={OTHER_SORTS.find(({ value }) => value === sort)?.value}
        onChange={(sortBy) =>
          onChange(withSort(req, sortBy ?? defaultSort(req.keyword)))
        }
      />
    </>
  );
};

/** 추천순에서만 보이는 직군, 추천 단계, 추천 기준. 왼쪽 필터와 같은 조건을 바꿈 */
export const RecommendBar = ({ req, onChange }: Props) => (
  <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
    <div role="group" aria-label="추천 직군" className="flex gap-1.5">
      {[undefined, ...JOB_GROUPS].map((jobGroup) => (
        <ToggleChip
          key={jobGroup ?? "ALL"}
          selected={req.jobGroup === jobGroup}
          onClick={() => onChange(withJobGroup(req, jobGroup))}
        >
          {jobGroup ? JOB_GROUP_LABELS[jobGroup] : "전체"}
        </ToggleChip>
      ))}
    </div>
    <div role="group" aria-label="추천 단계" className="flex gap-1.5">
      {RECOMMEND_LEVELS.map((level) => (
        <ToggleChip
          key={level}
          selected={req.recommendLevels?.includes(level) ?? false}
          onClick={() =>
            onChange({
              ...req,
              recommendLevels: toggled(req.recommendLevels, level),
            })
          }
        >
          {LEVEL_LABELS[level]}
        </ToggleChip>
      ))}
    </div>
    <div className="flex items-center gap-1.5 text-sm text-gray-500">
      추천 기준
      <InlineSelect<RecommendCategory>
        label="추천 기준"
        allLabel="종합"
        options={CATEGORY_OPTIONS}
        value={req.recommendCategory}
        onChange={(recommendCategory) =>
          onChange({ ...req, recommendCategory })
        }
      />
    </div>
  </div>
);
