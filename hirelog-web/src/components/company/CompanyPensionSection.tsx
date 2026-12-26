import type {
  CompanyPensionMonthView,
  CompanyPensionView,
  CompanyProfileDetailView,
} from "../../types/company";
import { formatMonth, pensionEmptyMessage } from "../../utils/companyInfo";
import { CompanyFactList } from "./CompanyFactList";
import { CompanySection } from "./CompanySection";

const EVIDENCE_LABELS: Record<string, string> = {
  ADDRESS: "주소",
  EMPLOYEES: "사원 수",
};

const CELL = "px-2 py-2.5 text-right tabular-nums";

function MonthTable({ months }: { months: CompanyPensionMonthView[] }) {
  return (
    <table className="w-full text-sm text-gray-800">
      <caption className="mb-2 text-left text-sm text-gray-500">
        달마다 가입자 수, 입사, 퇴사
      </caption>
      <thead className="border-b border-gray-200 text-gray-500">
        <tr>
          <th scope="col" className="py-2.5 pr-2 text-left font-semibold">
            달
          </th>
          {["가입자", "입사", "퇴사"].map((label) => (
            <th key={label} scope="col" className={`${CELL} font-semibold`}>
              {label}
            </th>
          ))}
        </tr>
      </thead>
      <tbody className="divide-y divide-gray-100">
        {months.map(({ month, employees, hired, left }) => (
          <tr key={month}>
            <th scope="row" className="py-2.5 pr-2 text-left font-medium">
              {formatMonth(month)}
            </th>
            <td className={`${CELL} font-bold`}>
              {employees.toLocaleString()}명
            </td>
            <td className={CELL}>{hired.toLocaleString()}명</td>
            <td className={CELL}>{left.toLocaleString()}명</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function PensionContent({ pension }: { pension: CompanyPensionView }) {
  const evidence = pension.evidence.map((key) => EVIDENCE_LABELS[key] ?? key);
  return (
    <CompanySection
      title="국민연금"
      footnote={`국민연금 가입 사업장 자료를 ${pension.collectedAt}에 마지막으로 찾아봤어요. 입사와 퇴사는 가입과 상실을 센 값이라 실제와 다를 수 있어요.`}
    >
      <CompanyFactList
        facts={[
          { label: "사업장", value: pension.workplaceName },
          { label: "업종", value: pension.industry },
          { label: "주소", value: pension.address },
          { label: "확인 근거", value: evidence.join(", ") },
        ]}
      />
      <MonthTable months={pension.months} />
    </CompanySection>
  );
}

export function CompanyPensionSection({
  company,
}: {
  company: CompanyProfileDetailView;
}) {
  if (company.pension) return <PensionContent pension={company.pension} />;
  return (
    <CompanySection title="국민연금">
      <p className="text-[15px] text-gray-600">
        {pensionEmptyMessage(company.pensionStatus, company.pensionReason)}
      </p>
    </CompanySection>
  );
}
