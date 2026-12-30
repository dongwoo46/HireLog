import { Link } from "react-router-dom";
import { useCurrentCompany } from "../../hooks/useCurrentCompany";
import { useSearchPicker } from "../../hooks/useSearchPickers";
import { companyService } from "../../services/companyService";
import type { CurrentCompanyChoice } from "../../types/comparison";
import { ToggleChip } from "../common/ToggleChip";
import { CurrentCompanyStatus } from "./CurrentCompanyStatus";

const MAX_OPTIONS = 8;
const INPUT =
  "h-10 w-full max-w-sm rounded-lg border border-gray-200 px-3 text-sm outline-none focus:border-[#3FB6B2]";

const searchCompanies = async (name?: string) =>
  name ? (await companyService.getCompanies(name, 0)).items : [];

interface PickerProps {
  disabled: boolean;
  onChoose: (choice: CurrentCompanyChoice) => void;
}

const CompanySearch = ({ disabled, onChoose }: PickerProps) => {
  const { query, setQuery, options, loading } = useSearchPicker(
    searchCompanies,
    "회사",
  );
  return (
    <div className="space-y-2.5">
      <input
        type="search"
        aria-label="회사 이름 검색"
        placeholder="회사 이름 검색"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        className={INPUT}
      />
      {query && !loading && options.length === 0 && (
        <p className="text-xs text-gray-500">
          모은 회사 중에는 없어요.{" "}
          <Link to="/companies" className="text-[#1f8a83] underline">
            회사 목록에서 추가
          </Link>
          한 뒤 골라 주세요.
        </p>
      )}
      <div className="flex flex-wrap gap-1.5">
        {options.slice(0, MAX_OPTIONS).map(({ id, name }) => (
          <ToggleChip
            key={id}
            selected={false}
            // 저장 중 다시 누름 방지
            onClick={() => disabled || onChoose({ companyProfileId: id })}
          >
            {name}
          </ToggleChip>
        ))}
      </div>
    </div>
  );
};

export const CurrentCompanyField = () => {
  const { company, isLoading, hasFailed, isSaving, change } =
    useCurrentCompany();
  if (isLoading) {
    return <p className="text-sm text-gray-500">불러오는 중이에요.</p>;
  }
  if (hasFailed) {
    return (
      <p className="text-sm text-gray-500">
        우리 회사를 불러오지 못했어요. 잠시 뒤에 다시 열어 주세요.
      </p>
    );
  }
  if (company) {
    return (
      <CurrentCompanyStatus
        company={company}
        disabled={isSaving}
        onClear={() => change(null)}
      />
    );
  }
  return <CompanySearch disabled={isSaving} onChoose={change} />;
};
