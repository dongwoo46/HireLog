import type { NamedCompany } from "../../hooks/useJobPreference";
import { useSearchPicker } from "../../hooks/useSearchPickers";
import { companyService } from "../../services/companyService";
import { ToggleChip } from "../common/ToggleChip";

const MAX_OPTIONS = 8;

const searchCompanies = async (name?: string): Promise<NamedCompany[]> =>
  name ? (await companyService.getCompanies(name, 0)).items : [];

interface Props {
  company: NamedCompany | null;
  onChange: (company: NamedCompany | null) => void;
}

export const CurrentCompanyField = ({ company, onChange }: Props) => {
  const { query, setQuery, options, loading } = useSearchPicker(
    searchCompanies,
    "회사",
  );
  if (company) {
    return (
      <div className="flex items-center gap-3 text-sm">
        <span className="font-semibold text-gray-900">{company.name}</span>
        <button
          type="button"
          onClick={() => onChange(null)}
          className="min-h-8 text-xs text-gray-500 underline"
        >
          지우기
        </button>
      </div>
    );
  }
  return (
    <div className="space-y-2.5">
      <input
        type="search"
        aria-label="지금 회사 검색"
        placeholder="회사 이름 검색"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        className="h-10 w-full max-w-sm rounded-lg border border-gray-200 px-3 text-sm outline-none focus:border-[#3FB6B2]"
      />
      {query && !loading && options.length === 0 && (
        <p className="text-xs text-gray-500">이름이 맞는 회사가 없어요.</p>
      )}
      <div className="flex flex-wrap gap-1.5">
        {options.slice(0, MAX_OPTIONS).map(({ id, name }) => (
          <ToggleChip
            key={id}
            selected={false}
            onClick={() => onChange({ id, name })}
          >
            {name}
          </ToggleChip>
        ))}
      </div>
    </div>
  );
};
