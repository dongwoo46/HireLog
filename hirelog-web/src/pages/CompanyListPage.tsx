import { useState, type FormEvent } from "react";
import { useSearchParams } from "react-router-dom";
import { TbSearch } from "react-icons/tb";
import { CompanyAddForm } from "../components/company/CompanyAddForm";
import { CompanyFilterPanel } from "../components/company/CompanyFilterPanel";
import { CompanyListResult } from "../components/company/CompanyListResult";
import { useCompanies, useCompanyIndustries } from "../hooks/useCompanies";
import type { CompanyFilter } from "../types/company";
import {
  isFiltered,
  parseCompanySearch,
  toCompanyParams,
} from "../utils/companyFilter";

/** 주소에 검색어, 조건, 쪽을 두어 상세에서 뒤로 와도 그대로 보임 */
export default function CompanyListPage() {
  const [params, setParams] = useSearchParams();
  const { query, page, filter } = parseCompanySearch(params);
  const { data, isError, refetch } = useCompanies(query, filter, page);
  const industries = useCompanyIndustries().data ?? [];
  const [isAddOpen, setAddOpen] = useState(false);

  const search = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const name = String(new FormData(event.currentTarget).get("q")).trim();
    setParams(toCompanyParams({ query: name, filter, page: 0 }));
  };

  const changeFilter = (next: CompanyFilter) =>
    setParams(toCompanyParams({ query, filter: next, page: 0 }), {
      replace: true,
    });

  const changePage = (next: number) => {
    setParams(toCompanyParams({ query, filter, page: next }));
    window.scrollTo({ top: 0 });
  };

  return (
    <div className="min-h-screen bg-[#F8F9FA] px-4 pb-20 pt-24 sm:px-6">
      <div className="mx-auto max-w-5xl">
        <h1 className="text-2xl font-bold text-gray-900">회사</h1>
        <p className="mt-1 text-sm text-gray-500">
          공고를 낸 회사의 규모, 매출, 연봉을 모았어요.
        </p>
        <form
          key={query}
          onSubmit={search}
          role="search"
          className="mb-4 mt-8 flex"
        >
          <input
            name="q"
            type="search"
            defaultValue={query}
            aria-label="회사 이름"
            placeholder="회사 이름"
            className="min-w-0 flex-1 rounded-l-xl border border-gray-200 bg-white px-4 py-3 text-[15px]"
          />
          <button
            type="submit"
            className="flex shrink-0 items-center gap-1.5 rounded-r-xl bg-gray-900 px-5 text-sm font-bold text-white hover:bg-black"
          >
            <TbSearch size={18} aria-hidden /> 찾기
          </button>
        </form>
        <button
          type="button"
          aria-expanded={isAddOpen}
          onClick={() => setAddOpen(!isAddOpen)}
          className="mb-4 min-h-11 rounded-xl border border-gray-200 bg-white px-4 text-sm font-semibold text-gray-700"
        >
          {isAddOpen ? "회사 추가 닫기" : "원하는 회사 추가"}
        </button>
        {isAddOpen && <CompanyAddForm />}
        <CompanyFilterPanel
          filter={filter}
          industries={industries}
          onChange={changeFilter}
        />
        <CompanyListResult
          result={data}
          hasFailed={isError}
          query={query}
          isFiltered={isFiltered(filter)}
          onRetry={refetch}
          onPageChange={changePage}
        />
      </div>
    </div>
  );
}
