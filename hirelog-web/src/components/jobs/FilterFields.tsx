import {
  TbBriefcase,
  TbBuilding,
  TbCalendar,
  TbCategory,
  TbSearch,
  TbUsers,
  TbWorld,
} from "react-icons/tb";
import type { useSearchPickers } from "../../hooks/useSearchPickers";
import type { JobSummarySearchReq } from "../../types/jobSummary";
import {
  isDateRangeInvalid,
  type FilterListKey,
  type FilterSelection,
} from "../../utils/jobSearchFilter";
import {
  FilterSection,
  SearchableMultiPicker,
  StaticMultiPicker,
} from "./FilterPickers";
import { COMPANY_DOMAIN_OPTIONS, COMPANY_SIZE_OPTIONS } from "./filterOptions";

interface PickerProps {
  selected: FilterSelection;
  onToggle: (key: FilterListKey, value: string) => void;
}

export const SearchPickerFields = ({
  pickers,
  selected,
  onToggle,
}: PickerProps & { pickers: ReturnType<typeof useSearchPickers> }) => (
  <>
    <FilterSection title="기업 / 브랜드" icon={<TbBuilding />}>
      <SearchableMultiPicker
        placeholder="브랜드 검색"
        query={pickers.brand.query}
        onQueryChange={pickers.brand.setQuery}
        selectedValues={selected.brandNames}
        options={pickers.brand.options}
        loading={pickers.brand.loading}
        onToggle={(name) => onToggle("brandNames", name)}
      />
    </FilterSection>
    <FilterSection title="직무 카테고리" icon={<TbCategory />}>
      <SearchableMultiPicker
        placeholder="직무 카테고리 검색"
        query={pickers.category.query}
        onQueryChange={pickers.category.setQuery}
        selectedValues={selected.positionCategoryNames}
        options={pickers.category.options}
        loading={pickers.category.loading}
        onToggle={(name) => onToggle("positionCategoryNames", name)}
      />
    </FilterSection>
    <FilterSection title="포지션" icon={<TbBriefcase />}>
      <SearchableMultiPicker
        placeholder="포지션 검색"
        query={pickers.position.query}
        onQueryChange={pickers.position.setQuery}
        selectedValues={selected.positionNames}
        options={pickers.position.options}
        loading={pickers.position.loading}
        onToggle={(name) => onToggle("positionNames", name)}
      />
    </FilterSection>
    <FilterSection title="기술 스택" icon={<TbSearch />}>
      <SearchableMultiPicker
        placeholder="기술 스택 검색"
        query={pickers.techStack.query}
        onQueryChange={pickers.techStack.setQuery}
        selectedValues={selected.techStacks}
        options={pickers.techStack.options}
        loading={pickers.techStack.loading}
        onToggle={(name) => onToggle("techStacks", name)}
      />
    </FilterSection>
  </>
);

export const CompanyFields = ({ selected, onToggle }: PickerProps) => (
  <>
    <FilterSection title="회사 도메인" icon={<TbWorld />}>
      <StaticMultiPicker
        options={COMPANY_DOMAIN_OPTIONS}
        selectedValues={selected.companyDomains}
        onToggle={(value) => onToggle("companyDomains", value)}
      />
    </FilterSection>
    <FilterSection title="회사 규모" icon={<TbUsers />}>
      <StaticMultiPicker
        options={COMPANY_SIZE_OPTIONS}
        selectedValues={selected.companySizes}
        onToggle={(value) => onToggle("companySizes", value)}
      />
    </FilterSection>
  </>
);

export const CreatedAtField = ({
  filters,
  onChange,
}: {
  filters: JobSummarySearchReq;
  onChange: (changed: JobSummarySearchReq) => void;
}) => (
  <FilterSection title="등록일" icon={<TbCalendar />}>
    <div className="flex items-center gap-2">
      <input
        type="date"
        aria-label="등록일 시작"
        value={filters.createdFrom || ""}
        max={filters.createdTo || undefined}
        onChange={(e) => onChange({ createdFrom: e.target.value || undefined })}
        className="h-10 min-w-0 flex-1 rounded-lg border border-gray-200 px-3 text-sm text-gray-700 outline-none focus:border-[#4CDFD5]"
      />
      <span className="text-gray-400">~</span>
      <input
        type="date"
        aria-label="등록일 종료"
        value={filters.createdTo || ""}
        min={filters.createdFrom || undefined}
        onChange={(e) => onChange({ createdTo: e.target.value || undefined })}
        className="h-10 min-w-0 flex-1 rounded-lg border border-gray-200 px-3 text-sm text-gray-700 outline-none focus:border-[#4CDFD5]"
      />
    </div>
    {isDateRangeInvalid(filters) && (
      <p className="text-xs text-rose-500">시작일이 종료일보다 늦습니다.</p>
    )}
  </FilterSection>
);
