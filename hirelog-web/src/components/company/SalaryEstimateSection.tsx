import type { CompanySalaryEstimateView } from "../../types/company";
import { formatMonth, formatWon } from "../../utils/companyInfo";
import { CompanySection } from "./CompanySection";

export function SalaryEstimateSection({
  estimate,
}: {
  estimate: CompanySalaryEstimateView;
}) {
  return (
    <CompanySection
      title="계산한 추정값"
      footnote="월 소득 상한까지만 반영돼 연봉이 높은 회사는 실제보다 낮게 나와요."
    >
      <dl>
        <dt className="text-sm text-gray-500">추정 연봉</dt>
        <dd className="mt-1 text-lg font-bold text-gray-900">
          {formatWon(estimate.salary)}
        </dd>
      </dl>
      <p className="text-[15px] leading-relaxed text-gray-600">
        {formatMonth(estimate.month)} 국민연금 고지금액{" "}
        {formatWon(estimate.amount)}을 가입자{" "}
        {estimate.employees.toLocaleString()}명과 보험료율{" "}
        {estimate.ratePercent}%로 나누고 12를 곱했어요.
      </p>
    </CompanySection>
  );
}
