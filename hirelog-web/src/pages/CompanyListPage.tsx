import type { FormEvent } from "react";
import { useSearchParams } from "react-router-dom";
import { TbSearch } from "react-icons/tb";
import { CompanyListResult } from "../components/company/CompanyListResult";
import { useCompanies } from "../hooks/useCompanies";

/** 주소에 검색어와 쪽을 두어 상세에서 뒤로 와도 그대로 보임 */
export default function CompanyListPage() {
  const [params, setParams] = useSearchParams();
  const query = params.get("q") ?? "";
  const page = Math.max(0, Math.trunc(Number(params.get("page"))) || 0);
  const { data, isError, refetch } = useCompanies(query, page);

  const search = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const name = String(new FormData(event.currentTarget).get("q")).trim();
    setParams(name ? { q: name } : {});
  };

  const changePage = (next: number) => {
    setParams({ ...(query && { q: query }), page: String(next) });
    window.scrollTo({ top: 0 });
  };

  return (
    <div className="min-h-screen bg-[#F8F9FA] px-4 pb-20 pt-24 sm:px-6">
      <div className="mx-auto max-w-5xl">
        <h1 className="text-2xl font-bold text-gray-900">회사</h1>
        <p className="mt-1 text-sm text-gray-500">
          공고를 낸 회사의 규모, 매출, 연봉을 모았어요.
        </p>
        <form key={query} onSubmit={search} role="search" className="my-8 flex">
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
        <CompanyListResult
          result={data}
          hasFailed={isError}
          query={query}
          onRetry={refetch}
          onPageChange={changePage}
        />
      </div>
    </div>
  );
}
