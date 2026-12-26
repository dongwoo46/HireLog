import { useEffect, useMemo, useState } from "react";
import { TbAdjustmentsHorizontal, TbSearch } from "react-icons/tb";
import { useRecentKeywords } from "../hooks/useRecentKeywords";
import type { JobSummarySearchReq } from "../types/jobSummary";
import { cleanSearchReq, withSearchDefaults } from "../utils/jobSearchFilter";
import { JobSummaryFilterModal } from "./JobSummaryFilterModal";
import { CareerSelect } from "./jobs/CareerSelect";
import { PostingStatusSelect } from "./jobs/PostingStatusSelect";
import { RecentKeywords } from "./jobs/RecentKeywords";
import { SearchTips } from "./jobs/SearchTips";

interface Props {
  onSearch: (params: JobSummarySearchReq) => void;
  initialParams?: JobSummarySearchReq;
}

const NO_PARAMS: JobSummarySearchReq = {};

/** 부모가 준 조건에서 시작하고, 그 내용이 바뀌면 따라 바뀌는 입력값 */
const useSearchForm = (initialParams: JobSummarySearchReq) => {
  const initialKey = JSON.stringify(withSearchDefaults(initialParams));
  const initial = useMemo(
    () => JSON.parse(initialKey) as JobSummarySearchReq,
    [initialKey],
  );
  const [params, setParams] = useState<JobSummarySearchReq>(initial);

  useEffect(() => {
    setParams(initial);
  }, [initial]);

  return [params, setParams] as const;
};

const Divider = () => (
  <div className="hidden h-5 w-px shrink-0 bg-gray-200 md:block" />
);

interface BarProps {
  params: JobSummarySearchReq;
  onChange: (changed: JobSummarySearchReq) => void;
  onSubmit: () => void;
  onOpenFilter: () => void;
}

const SearchBar = ({ params, onChange, onSubmit, onOpenFilter }: BarProps) => (
  <div className="flex flex-wrap items-center gap-2 sm:gap-3">
    <TbSearch size={20} className="text-[#4CDFD5] shrink-0" />

    <input
      type="text"
      value={params.keyword || ""}
      onChange={(e) => onChange({ keyword: e.target.value })}
      onKeyDown={(e) => {
        if (e.key === "Enter") onSubmit();
      }}
      placeholder="예: 네이버, 프론트엔드, React"
      className="min-w-0 flex-1 basis-3/4 bg-transparent md:basis-0 text-base font-medium text-gray-800 outline-none placeholder:text-gray-400"
    />

    <SearchTips />
    <Divider />
    <CareerSelect
      value={params.careerType}
      onChange={(careerType) => onChange({ careerType })}
    />
    <Divider />
    <PostingStatusSelect
      value={params.postingStatus}
      onChange={(postingStatus) => onChange({ postingStatus })}
    />
    <Divider />
    <button
      type="button"
      onClick={onOpenFilter}
      className="flex items-center text-gray-500 hover:text-[#4CDFD5] transition-colors shrink-0"
    >
      <TbAdjustmentsHorizontal size={20} />
    </button>

    <button
      type="submit"
      className="bg-[#4CDFD5] hover:bg-[#3CCFC5] text-white font-black rounded-xl transition-colors shrink-0 px-5 py-2 text-sm"
    >
      검색
    </button>

    <Divider />
    <a
      href="/jd/request"
      className="bg-gray-900 hover:bg-gray-800 text-white font-black rounded-xl transition-colors shrink-0 px-4 py-2 text-sm whitespace-nowrap"
    >
      JD 등록
    </a>
  </div>
);

export const JobSummarySearch = ({
  onSearch,
  initialParams = NO_PARAMS,
}: Props) => {
  const [isFilterModalOpen, setIsFilterModalOpen] = useState(false);
  const [params, setParams] = useSearchForm(initialParams);
  const recent = useRecentKeywords();

  const update = (changed: JobSummarySearchReq) =>
    setParams((prev) => ({ ...prev, ...changed }));

  const handleSubmit = (e?: React.FormEvent) => {
    e?.preventDefault();
    const cleaned = cleanSearchReq(params);
    if (cleaned.keyword) recent.add(cleaned.keyword);
    onSearch(cleaned);
  };

  const handleApplyFilters = (filters: JobSummarySearchReq) => {
    const cleaned = cleanSearchReq({ ...params, ...filters });
    setParams(cleaned);
    onSearch(cleaned);
  };

  const handleReset = () => {
    const reset: JobSummarySearchReq = {
      keyword: params.keyword,
      careerType: params.careerType,
      careerTypes: params.careerTypes,
      postingStatus: params.postingStatus,
      companyDomains: params.companyDomains,
      companySizes: params.companySizes,
      sortBy: "CREATED_AT_DESC",
    };
    setParams(reset);
    onSearch(cleanSearchReq(reset));
  };

  return (
    <>
      <form onSubmit={handleSubmit} className="mx-auto w-full max-w-4xl">
        <div className="relative rounded-2xl border border-gray-100 bg-white px-4 py-4 shadow-md sm:px-5">
          <SearchBar
            params={params}
            onChange={update}
            onSubmit={handleSubmit}
            onOpenFilter={() => setIsFilterModalOpen(true)}
          />
          {recent.keywords.length > 0 && (
            <RecentKeywords
              keywords={recent.keywords}
              onSelect={(keyword) => {
                update({ keyword });
                onSearch({ ...params, keyword });
              }}
              onRemove={recent.remove}
              onClear={recent.clear}
            />
          )}
        </div>
      </form>

      <JobSummaryFilterModal
        isOpen={isFilterModalOpen}
        onClose={() => setIsFilterModalOpen(false)}
        filters={params}
        onApply={handleApplyFilters}
        onReset={handleReset}
      />
    </>
  );
};
