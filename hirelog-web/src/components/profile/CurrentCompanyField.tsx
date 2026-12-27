import { useState } from "react";
import { useCurrentCompany } from "../../hooks/useCurrentCompany";
import { useSearchPicker } from "../../hooks/useSearchPickers";
import { companyService } from "../../services/companyService";
import type { CurrentCompanyChoice } from "../../types/comparison";
import { ToggleChip } from "../common/ToggleChip";
import { CurrentCompanyStatus } from "./CurrentCompanyStatus";
import { PensionWorkplaces } from "./PensionWorkplaces";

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
          모은 회사 중에는 없어요. 국민연금에서 찾거나 원티드 주소로 등록해
          주세요.
        </p>
      )}
      <div className="flex flex-wrap gap-1.5">
        {options.slice(0, MAX_OPTIONS).map(({ id, name }) => (
          <ToggleChip
            key={id}
            selected={false}
            onClick={() => onChoose({ companyProfileId: id })}
          >
            {name}
          </ToggleChip>
        ))}
      </div>
      {query.trim() && (
        <PensionWorkplaces
          name={query.trim()}
          disabled={disabled}
          onChoose={onChoose}
        />
      )}
    </div>
  );
};

const RegisterForm = ({ disabled, onChoose }: PickerProps) => {
  const [wantedAddress, setWantedAddress] = useState("");
  const [formerName, setFormerName] = useState("");
  return (
    <form
      className="space-y-2"
      onSubmit={(e) => {
        e.preventDefault();
        onChoose({ wantedAddress, formerName: formerName || undefined });
      }}
    >
      <p className="text-xs text-gray-500">
        원티드에서 회사 페이지를 열고 주소를 붙여 주세요.
      </p>
      <input
        aria-label="원티드 회사 주소"
        placeholder="https://www.wanted.co.kr/company/번호"
        value={wantedAddress}
        onChange={(e) => setWantedAddress(e.target.value)}
        className={INPUT}
      />
      <input
        aria-label="옛 이름"
        placeholder="옛 이름 (이름이 바뀐 회사만)"
        maxLength={100}
        value={formerName}
        onChange={(e) => setFormerName(e.target.value)}
        className={INPUT}
      />
      <button
        type="submit"
        disabled={disabled || !wantedAddress.trim()}
        className="min-h-11 rounded-xl bg-[#4CDFD5] px-6 text-sm font-bold text-[#083a37] disabled:opacity-50"
      >
        등록
      </button>
    </form>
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
  return (
    <div className="space-y-5">
      <CompanySearch disabled={isSaving} onChoose={change} />
      <RegisterForm disabled={isSaving} onChoose={change} />
    </div>
  );
};
