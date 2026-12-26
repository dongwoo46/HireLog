import type {
  CompanyCorporationView,
  CompanySourceView,
} from "../../types/company";
import { formatWon, sourceEmptyMessage } from "../../utils/companyInfo";
import { CompanyFactList } from "./CompanyFactList";
import { CompanyFinanceTable } from "./CompanyFinanceTable";
import { CompanySection } from "./CompanySection";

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
        <CompanyFinanceTable finances={finances} />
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
