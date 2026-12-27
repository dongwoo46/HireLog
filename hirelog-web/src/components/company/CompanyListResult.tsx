import type { CompanyProfileListView } from "../../types/company";
import type { PagedResult } from "../../types/jobSummary";
import { ESTIMATE_NOTE, hasEstimate } from "../../utils/companyInfo";
import { Pagination } from "../common/Pagination";
import { CompanyRow } from "./CompanyRow";

interface CompanyListResultProps {
  result?: PagedResult<CompanyProfileListView>;
  hasFailed: boolean;
  query: string;
  isFiltered: boolean;
  onRetry: () => void;
  onPageChange: (page: number) => void;
}

const BOX =
  "rounded-3xl border border-gray-100 bg-white px-6 py-16 text-center text-gray-600";

export function CompanyListResult({
  result,
  hasFailed,
  query,
  isFiltered,
  onRetry,
  onPageChange,
}: CompanyListResultProps) {
  if (hasFailed)
    return (
      <div role="alert" className={BOX}>
        <p>회사 목록을 불러오지 못했어요.</p>
        <button
          onClick={onRetry}
          className="mt-4 text-sm font-bold text-[#1f8a83] underline"
        >
          다시 시도
        </button>
      </div>
    );
  if (!result)
    return (
      <p role="status" className={BOX}>
        회사 목록을 불러오고 있어요.
      </p>
    );
  if (!result.items.length)
    return (
      <p className={BOX}>
        {result.totalElements
          ? "이 쪽에는 회사가 없어요."
          : isFiltered
            ? "조건에 맞는 회사가 없어요. 조건을 줄여 보세요."
            : query
              ? `«${query}»에 맞는 회사가 없어요.`
              : "아직 모은 회사가 없어요."}
      </p>
    );
  return (
    <>
      <p className="mb-3 text-sm text-gray-500">
        {result.totalElements.toLocaleString()}곳
      </p>
      <ul className="divide-y divide-gray-100 overflow-hidden rounded-3xl border border-gray-100 bg-white">
        {result.items.map((company) => (
          <CompanyRow key={company.id} company={company} />
        ))}
      </ul>
      {result.items.some(({ summary }) => hasEstimate(summary)) && (
        <p className="mt-3 text-xs text-gray-500">{ESTIMATE_NOTE}</p>
      )}
      <Pagination
        currentPage={result.page}
        totalPages={result.totalPages}
        onPageChange={onPageChange}
      />
    </>
  );
}
