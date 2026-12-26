import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { jdSummaryService } from "../services/jdSummaryService";
import type { CompanyInfoView } from "../types/jobSummary";
import {
  ESTIMATE_NOTE,
  hasEstimate,
  METRIC_LABELS,
  metricOrigin,
  metricValue,
} from "../utils/companyInfo";
import { CompanySection } from "./company/CompanySection";

function CompanySummary({ company }: { company: CompanyInfoView }) {
  const summary = company.summary ?? [];
  return (
    <CompanySection title="회사 정보">
      <div className="space-y-1 text-[15px]">
        <p className="font-bold text-gray-900">{company.name}</p>
        {company.industry && (
          <p className="text-gray-600">{company.industry}</p>
        )}
      </div>
      {summary.length > 0 && (
        <dl className="space-y-2.5 text-[15px]">
          {summary.map((metric) => (
            <div key={metric.type} className="flex flex-wrap gap-x-3">
              <dt className="w-20 shrink-0 text-gray-500">
                {METRIC_LABELS[metric.type]}
              </dt>
              <dd className="font-bold text-gray-900">{metricValue(metric)}</dd>
              <dd className="text-xs leading-6 text-gray-500">
                {metricOrigin(metric)}
              </dd>
            </div>
          ))}
        </dl>
      )}
      {hasEstimate(summary) && (
        <p className="text-xs text-gray-500">{ESTIMATE_NOTE}</p>
      )}
      {company.companyId && (
        <Link
          to={`/companies/${company.companyId}`}
          className="inline-block text-sm font-bold text-[#1f8a83] underline"
        >
          회사 정보 상세 보기
        </Link>
      )}
    </CompanySection>
  );
}

/** 공고를 낸 회사의 요약. 아직 모으지 못한 회사면 아무것도 그리지 않음 */
export function CompanyInfoSection({ jobSummaryId }: { jobSummaryId: number }) {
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
  return company && <CompanySummary company={company} />;
}
