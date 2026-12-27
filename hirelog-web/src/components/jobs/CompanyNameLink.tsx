import { Link } from "react-router-dom";
import type { JobSummaryView } from "../../types/jobSummary";
import { companyPathOf } from "../../utils/companyInfo";

/** 목록의 회사명. 누르면 회사 상세, 모으지 않은 회사는 글자만 */
export const CompanyNameLink = ({
  summary,
  className,
}: {
  summary: JobSummaryView;
  className: string;
}) => {
  const path = companyPathOf(summary);
  return path ? (
    <Link
      to={path}
      className={`${className} relative z-10 inline-flex min-w-0 max-w-full underline-offset-4 hover:underline`}
    >
      <span className="truncate">{summary.brandName}</span>
      <span aria-hidden className="shrink-0 pl-1">
        ›
      </span>
    </Link>
  ) : (
    <span className={`${className} truncate`}>{summary.brandName}</span>
  );
};
