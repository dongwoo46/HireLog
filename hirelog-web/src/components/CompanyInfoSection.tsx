import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { jdSummaryService } from "../services/jdSummaryService";
import type { CompanyInfoView, CompanyMetricType } from "../types/jobSummary";
import {
  ESTIMATE_NOTE,
  hasEstimate,
  metricLabelWithYear,
  metricOrigin,
  metricValue,
} from "../utils/companyInfo";

/** 공고를 읽을 때 먼저 볼 값. 입사·퇴사는 회사 상세에서 */
const CORE_METRICS: CompanyMetricType[] = [
  "AVERAGE_SALARY",
  "ESTIMATED_SALARY",
  "EMPLOYEES",
  "SALES",
  "OPERATING_PROFIT",
];

function CompanyHighlights({
  company,
  opensInNewTab,
}: {
  company: CompanyInfoView;
  opensInNewTab: boolean;
}) {
  const summary = company.summary ?? [];
  const metrics = CORE_METRICS.flatMap(
    (type) => summary.find((metric) => metric.type === type) ?? [],
  );
  return (
    <section
      aria-label="회사 정보"
      className="space-y-3 rounded-2xl border border-gray-100 bg-white p-5"
    >
      <div className="flex flex-wrap items-baseline gap-x-2.5">
        {company.companyId ? (
          <Link
            to={`/companies/${company.companyId}`}
            target={opensInNewTab ? "_blank" : undefined}
            className="text-base font-extrabold text-gray-900 underline decoration-[#3FB6B2] underline-offset-4 hover:text-[#1f8a83]"
          >
            {company.name} <span aria-hidden>›</span>
          </Link>
        ) : (
          <p className="text-base font-extrabold text-gray-900">
            {company.name}
          </p>
        )}
        {company.industry && (
          <p className="text-sm text-gray-500">{company.industry}</p>
        )}
      </div>
      {metrics.length > 0 && (
        <dl className="grid grid-cols-2 gap-3 sm:grid-cols-4">
          {metrics.map((metric) => (
            <div key={metric.type} className="min-w-0">
              <dt className="text-xs text-gray-500">
                {metricLabelWithYear(metric)}
              </dt>
              <dd className="text-[15px] font-bold text-gray-900">
                {metricValue(metric)}
              </dd>
              <dd className="text-[11px] text-gray-400">
                {metricOrigin(metric)}
              </dd>
            </div>
          ))}
        </dl>
      )}
      {hasEstimate(metrics) && (
        <p className="text-[11px] text-gray-400">{ESTIMATE_NOTE}</p>
      )}
    </section>
  );
}

/** 공고를 낸 회사의 핵심 값. 아직 모으지 못한 회사면 아무것도 그리지 않음 */
export function CompanyInfoSection({
  jobSummaryId,
  opensInNewTab = false,
}: {
  jobSummaryId: number;
  opensInNewTab?: boolean;
}) {
  const [company, setCompany] = useState<CompanyInfoView | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let ignore = false;
    setCompany(null);
    setFailed(false);
    jdSummaryService
      .getCompany(jobSummaryId)
      .then((result) => {
        if (!ignore) setCompany(result);
      })
      .catch((error) => {
        console.error(error);
        if (!ignore) setFailed(true);
      });
    return () => {
      ignore = true;
    };
  }, [jobSummaryId]);

  if (failed)
    return (
      <p className="px-2 text-sm text-gray-500">
        회사 정보를 불러오지 못했어요.
      </p>
    );
  return (
    company && (
      <CompanyHighlights company={company} opensInNewTab={opensInNewTab} />
    )
  );
}
