import type {
  CompanyDisclosureView,
  CompanySourceView,
  CompanyStaffView,
} from "../../types/company";
import { formatWon, sourceEmptyMessage } from "../../utils/companyInfo";
import { CompanyFactList } from "./CompanyFactList";
import { CompanyFinanceTable } from "./CompanyFinanceTable";
import { CompanySection } from "./CompanySection";

const TITLE = "전자공시(DART)";
const CELL = "py-2.5 pl-2 text-right tabular-nums";

function StaffTable({ staff }: { staff: CompanyStaffView[] }) {
  return (
    <table className="w-full text-sm text-gray-800">
      <caption className="mb-2 text-left text-sm text-gray-500">
        결산일마다 직원 수와 1인 평균 급여
      </caption>
      <thead className="border-b border-gray-200 text-gray-500">
        <tr>
          <th scope="col" className="py-2.5 text-left font-semibold">
            결산일
          </th>
          <th scope="col" className={`${CELL} font-semibold`}>
            직원 수
          </th>
          <th scope="col" className={`${CELL} font-semibold`}>
            평균 급여
          </th>
        </tr>
      </thead>
      <tbody className="divide-y divide-gray-100">
        {staff.map(({ baseDate, employees, averageSalary }) => (
          <tr key={baseDate}>
            <th scope="row" className="py-2.5 text-left font-medium">
              {baseDate}
            </th>
            <td className={CELL}>{employees.toLocaleString()}명</td>
            <td className={`${CELL} font-bold`}>
              {averageSalary == null ? "-" : formatWon(averageSalary)}
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function DisclosureContent({
  disclosure,
}: {
  disclosure: CompanyDisclosureView;
}) {
  const { finances, staff } = disclosure;
  return (
    <CompanySection
      title={TITLE}
      footnote={`금융감독원 전자공시의 사업보고서를 ${disclosure.collectedAt}에 마지막으로 찾아봤어요. 평균 급여는 보고서에 적힌 부문별 1인 평균을 인원에 맞춰 합친 값이에요.`}
    >
      <CompanyFactList
        facts={[
          { label: "회사", value: disclosure.corporationName },
          { label: "시장", value: disclosure.market },
          { label: "종목 코드", value: disclosure.stockCode },
        ]}
      />
      {finances.length > 0 ? (
        <CompanyFinanceTable finances={finances} />
      ) : (
        <p className="text-[15px] text-gray-600">
          보여줄 수 있는 원화 재무 자료가 없어요.
        </p>
      )}
      {staff.length > 0 && <StaffTable staff={staff} />}
    </CompanySection>
  );
}

export function CompanyDisclosureSection({
  source,
}: {
  source: CompanySourceView<CompanyDisclosureView>;
}) {
  if (source.data) return <DisclosureContent disclosure={source.data} />;
  return (
    <CompanySection title={TITLE}>
      <p className="text-[15px] text-gray-600">
        {sourceEmptyMessage("DART", source)}
      </p>
    </CompanySection>
  );
}
