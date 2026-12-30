import { useEffect, useMemo, useState } from "react";
import { TbSearch } from "react-icons/tb";
import { Link } from "react-router-dom";
import { useRecentKeywords } from "../hooks/useRecentKeywords";
import type { JobSummarySearchReq } from "../types/jobSummary";
import {
  cleanSearchReq,
  withKeyword,
  withSearchDefaults,
} from "../utils/jobSearchFilter";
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

interface BarProps {
  keyword: string;
  onChange: (keyword: string) => void;
}

const SearchBar = ({ keyword, onChange }: BarProps) => (
  <div className="flex items-center gap-2 sm:gap-3">
    <TbSearch size={20} className="shrink-0 text-[#3FB6B2]" />
    <input
      type="search"
      aria-label="공고 검색"
      value={keyword}
      onChange={(e) => onChange(e.target.value)}
      placeholder="공고 제목, 회사, 기술"
      className="min-w-0 flex-1 bg-transparent text-base font-medium text-gray-800 outline-none placeholder:text-gray-400"
    />
    <SearchTips />
    <button
      type="submit"
      className="min-h-10 shrink-0 rounded-xl bg-[#4CDFD5] px-4 text-sm font-bold text-[#083a37] transition-colors hover:bg-[#3CCFC5]"
    >
      검색
    </button>
    <Link
      to="/jd/request"
      className="hidden min-h-10 shrink-0 items-center rounded-xl bg-gray-900 px-4 text-sm font-bold text-white transition-colors hover:bg-gray-800 sm:inline-flex"
    >
      공고 등록
    </Link>
  </div>
);

export const JobSummarySearch = ({
  onSearch,
  initialParams = NO_PARAMS,
}: Props) => {
  const [params, setParams] = useSearchForm(initialParams);
  const recent = useRecentKeywords();

  const search = (keyword: string) => {
    // 입력 중인 값이 아니라 지금 적용된 검색어와 견줘야 기본 순서를 알 수 있음
    const cleaned = cleanSearchReq(
      withKeyword({ ...params, keyword: initialParams.keyword }, keyword),
    );
    if (cleaned.keyword) recent.add(cleaned.keyword);
    onSearch(cleaned);
  };

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        search(params.keyword ?? "");
      }}
      className="relative rounded-2xl border border-gray-200 bg-white px-4 py-3 shadow-sm"
    >
      <SearchBar
        keyword={params.keyword ?? ""}
        onChange={(keyword) => setParams((prev) => ({ ...prev, keyword }))}
      />
      {recent.keywords.length > 0 && (
        <RecentKeywords
          keywords={recent.keywords}
          onSelect={search}
          onRemove={recent.remove}
          onClear={recent.clear}
        />
      )}
    </form>
  );
};
