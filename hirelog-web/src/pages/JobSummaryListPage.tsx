import { useMemo, useState } from "react";
import { TbAdjustmentsHorizontal, TbMessageCircle } from "react-icons/tb";
import { Link, useSearchParams } from "react-router-dom";
import { Modal } from "../components/common/Modal";
import { JobSummarySearch } from "../components/JobSummarySearch";
import { AppliedFilters } from "../components/jobs/AppliedFilters";
import { appliedFilters } from "../components/jobs/filterLabels";
import { InlineSelect } from "../components/jobs/InlineSelect";
import { JobFilterPanel } from "../components/jobs/JobFilterPanel";
import { JobResults } from "../components/jobs/JobResults";
import { MyJobsBoard } from "../components/jobs/MyJobsBoard";
import { RagChatModal } from "../components/rag/RagChatModal";
import { useJobSearch } from "../hooks/useJobSearch";
import type { JobSummarySearchReq } from "../types/jobSummary";
import {
  RECOMMEND_CATEGORIES,
  type RecommendCategory,
} from "../types/recommendation";
import {
  parseSearchParams,
  RECOMMENDED_SORT,
  toSearchParams,
} from "../utils/jobSearchFilter";
import { CATEGORY_LABELS } from "../utils/recommendation";

const SORTS = [
  { value: RECOMMENDED_SORT, label: "추천순" },
  { value: "DEADLINE_ASC", label: "마감 임박순" },
  { value: "SAVE_COUNT_DESC", label: "북마크순" },
  { value: "CREATED_AT_ASC", label: "오래된순" },
] as const;

type Sort = (typeof SORTS)[number]["value"];

const CATEGORY_OPTIONS = RECOMMEND_CATEGORIES.map((value) => ({
  value,
  label: CATEGORY_LABELS[value],
}));

const DEFAULT_SORT = "CREATED_AT_DESC";

interface ToolbarProps {
  req: JobSummarySearchReq;
  onChange: (req: JobSummarySearchReq) => void;
  onOpenFilter: () => void;
}

const Toolbar = ({ req, onChange, onOpenFilter }: ToolbarProps) => {
  const count = appliedFilters(req).length;
  const sort = SORTS.find(({ value }) => value === req.sortBy)?.value;
  return (
    <div className="mb-3 flex items-start gap-3">
      <button
        type="button"
        onClick={onOpenFilter}
        className="inline-flex min-h-9 shrink-0 items-center gap-1.5 rounded-xl border border-gray-200 bg-white px-3 text-sm font-bold text-gray-700 lg:hidden"
      >
        <TbAdjustmentsHorizontal size={17} />
        필터{count > 0 && ` ${count}`}
      </button>
      <div className="min-w-0 flex-1 pt-1">
        <AppliedFilters req={req} onChange={onChange} />
      </div>
      <div className="flex shrink-0 flex-wrap justify-end gap-x-3 pt-1.5">
        {sort === RECOMMENDED_SORT && (
          <InlineSelect<RecommendCategory>
            label="추천 기준"
            allLabel="종합"
            options={CATEGORY_OPTIONS}
            value={req.recommendCategory}
            onChange={(recommendCategory) =>
              onChange({ ...req, recommendCategory })
            }
          />
        )}
        <InlineSelect<Sort>
          label="정렬"
          allLabel="최신순"
          options={SORTS}
          value={sort}
          onChange={(sortBy) =>
            onChange({
              ...req,
              sortBy: sortBy ?? DEFAULT_SORT,
              recommendCategory: undefined,
            })
          }
        />
      </div>
    </div>
  );
};

const JobSummaryListPage = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const [isRagModalOpen, setIsRagModalOpen] = useState(false);
  const [isFilterOpen, setIsFilterOpen] = useState(false);

  // 주소의 내용이 같으면 같은 객체. 객체가 바뀔 때마다 목록을 처음부터 다시 읽기 때문
  const queryKey = JSON.stringify(parseSearchParams(searchParams));
  const req = useMemo(
    () => JSON.parse(queryKey) as JobSummarySearchReq,
    [queryKey],
  );
  const { markUnsaved, ...search } = useJobSearch(req);
  const change = (next: JobSummarySearchReq) =>
    setSearchParams(toSearchParams(next));

  return (
    <div className="relative min-h-screen bg-[#F6F8FA] pb-20">
      <button
        type="button"
        onClick={() => setIsRagModalOpen(true)}
        className="fixed bottom-8 right-8 z-50 inline-flex items-center gap-2 rounded-full bg-[#4CDFD5] px-5 py-3 text-sm font-bold text-[#083a37] shadow-lg transition hover:brightness-95"
      >
        <TbMessageCircle size={18} />
        채용 도우미
      </button>

      <MyJobsBoard onUnsaved={markUnsaved} />

      <div className="mx-auto max-w-7xl px-4 pt-24 sm:px-6">
        <JobSummarySearch onSearch={change} initialParams={req} />
        <nav className="mt-3 flex gap-4 text-sm font-semibold text-[#1f7f7b]">
          <Link to="/jd/request" className="underline sm:hidden">
            공고 등록
          </Link>
          <Link to="/jd/rate" className="underline">
            이어서 평가하기
          </Link>
        </nav>
        <div className="mt-3 items-start gap-5 lg:grid lg:grid-cols-[264px_minmax(0,1fr)]">
          <aside
            aria-label="필터"
            className="hidden rounded-xl border border-gray-200 bg-white px-4 lg:sticky lg:top-24 lg:block lg:max-h-[calc(100dvh-7rem)] lg:overflow-y-auto lg:overscroll-contain"
          >
            <JobFilterPanel req={req} onChange={change} />
          </aside>
          <section aria-label="공고 목록">
            <Toolbar
              req={req}
              onChange={change}
              onOpenFilter={() => setIsFilterOpen(true)}
            />
            <JobResults req={req} {...search} />
          </section>
        </div>
      </div>

      <Modal
        isOpen={isFilterOpen}
        onClose={() => setIsFilterOpen(false)}
        title="필터"
        fullOnMobile
      >
        <JobFilterPanel req={req} onChange={change} />
        <button
          type="button"
          onClick={() => setIsFilterOpen(false)}
          className="sticky bottom-0 mt-4 min-h-12 w-full rounded-xl bg-[#4CDFD5] text-sm font-bold text-[#083a37]"
        >
          공고 보기
        </button>
      </Modal>

      <RagChatModal
        isOpen={isRagModalOpen}
        onClose={() => setIsRagModalOpen(false)}
      />
    </div>
  );
};

export default JobSummaryListPage;
