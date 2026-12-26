import type {
  CompanyCorporationView,
  CompanyFinanceView,
  CompanySourceView,
} from "../../types/company";
import {
  financeKind,
  formatWon,
  sourceEmptyMessage,
} from "../../utils/companyInfo";
import { CompanyFactList } from "./CompanyFactList";
import { CompanySection } from "./CompanySection";

const LABELS = ["매출액", "영업이익", "당기순이익"];

const amount = (value?: number | null) =>
  value == null ? "-" : formatWon(value);

function FinanceRow({ finance }: { finance: CompanyFinanceView }) {
  const values = [finance.sales, finance.operatingProfit, finance.netProfit];
  return (
    <tr className="block py-3 sm:table-row">
      <th scope="row" className="block text-left font-medium sm:table-cell">
        {finance.baseDate}
        <span className="ml-2 text-xs text-gray-500">
          {financeKind(finance.consolidated)}
        </span>
      </th>
      {values.map((value, index) => (
        <td
          key={LABELS[index]}
          className="mt-1.5 flex justify-between tabular-nums first-of-type:font-bold sm:table-cell sm:py-2.5 sm:pl-4 sm:text-right"
        >
          <span className="font-normal text-gray-500 sm:hidden">
            {LABELS[index]}
          </span>
          {amount(value)}
        </td>
      ))}
    </tr>
  );
}

/** 좁은 화면에서는 금액이 잘리지 않게 해마다 세로로 풂 */
function FinanceTable({ finances }: { finances: CompanyFinanceView[] }) {
  return (
    <table className="block w-full text-sm text-gray-800 sm:table">
      <caption className="mb-2 block text-left text-sm text-gray-500 sm:table-caption">
        결산일마다 매출액, 영업이익, 당기순이익
      </caption>
      <thead className="hidden border-b border-gray-200 text-gray-500 sm:table-header-group">
        <tr>
          <th scope="col" className="py-2.5 text-left font-semibold">
            결산일
          </th>
          {LABELS.map((label) => (
            <th
              key={label}
              scope="col"
              className="py-2.5 pl-4 text-right font-semibold"
            >
              {label}
            </th>
          ))}
        </tr>
      </thead>
      <tbody className="block divide-y divide-gray-100 sm:table-row-group">
        {finances.map((finance) => (
          <FinanceRow
            key={`${finance.baseDate} ${finance.consolidated}`}
            finance={finance}
          />
        ))}
      </tbody>
    </table>
  );
}

function CorporationContent({
  corporation,
}: {
  corporation: CompanyCorporationView;
}) {
  const { employees, averageSalary, finances } = corporation;
  return (
    <CompanySection
      title="금융위"
      footnote={`금융위원회 기업기본정보와 재무정보를 ${corporation.collectedAt}에 마지막으로 찾아봤어요. 연결은 자회사를 포함한 값이고 별도는 이 회사만의 값이에요.`}
    >
      <CompanyFactList
        facts={[
          { label: "법인", value: corporation.corporationName },
          { label: "대표자", value: corporation.representative },
          { label: "설립일", value: corporation.foundedOn },
          { label: "시장", value: corporation.market },
          { label: "주소", value: corporation.address },
          {
            label: "사원 수",
            value: employees && `${employees.toLocaleString()}명`,
          },
          {
            label: "평균 급여",
            value: averageSalary && formatWon(averageSalary),
          },
        ]}
      />
      {finances.length > 0 ? (
        <FinanceTable finances={finances} />
      ) : (
        <p className="text-[15px] text-gray-600">
          보여줄 수 있는 원화 재무 자료가 없어요.
        </p>
      )}
    </CompanySection>
  );
}

export function CompanyCorporationSection({
  source,
}: {
  source: CompanySourceView<CompanyCorporationView>;
}) {
  if (source.data) return <CorporationContent corporation={source.data} />;
  return (
    <CompanySection title="금융위">
      <p className="text-[15px] text-gray-600">
        {sourceEmptyMessage("FSC", source)}
      </p>
    </CompanySection>
  );
}
