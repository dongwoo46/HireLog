import type { CompanyFilter } from "../../types/company";
import { EMPLOYEE_RANGES, SALES_RANGES } from "../../utils/jobSearchFilter";
import { isFiltered } from "../../utils/companyFilter";
import { FilterGroup } from "../common/FilterGroup";
import { ToggleChip } from "../common/ToggleChip";
import {
  EMPLOYEE_LABELS,
  SALARY_OPTIONS,
  SALES_LABELS,
  salaryLabel,
} from "../jobs/filterLabels";

interface Props {
  filter: CompanyFilter;
  industries: string[];
  onChange: (filter: CompanyFilter) => void;
}

const toggle = <T,>(chosen: T[] = [], value: T) => {
  const next = chosen.includes(value)
    ? chosen.filter((item) => item !== value)
    : [...chosen, value];
  return next.length > 0 ? next : undefined;
};

const RangeGroups = ({ filter, onChange }: Omit<Props, "industries">) => (
  <>
    <FilterGroup title="사원 수">
      {EMPLOYEE_RANGES.map((range) => (
        <ToggleChip
          key={range}
          selected={filter.employees?.includes(range) ?? false}
          onClick={() =>
            onChange({
              ...filter,
              employees: toggle(filter.employees, range),
            })
          }
        >
          {EMPLOYEE_LABELS[range]}
        </ToggleChip>
      ))}
    </FilterGroup>
    <FilterGroup title="매출">
      {SALES_RANGES.map((range) => (
        <ToggleChip
          key={range}
          selected={filter.sales?.includes(range) ?? false}
          onClick={() =>
            onChange({ ...filter, sales: toggle(filter.sales, range) })
          }
        >
          {SALES_LABELS[range]}
        </ToggleChip>
      ))}
    </FilterGroup>
    <FilterGroup title="평균 연봉">
      {SALARY_OPTIONS.map((salary) => (
        <ToggleChip
          key={salary}
          selected={filter.minSalary === salary}
          onClick={() =>
            onChange({
              ...filter,
              minSalary: filter.minSalary === salary ? undefined : salary,
            })
          }
        >
          {salaryLabel(salary)}
        </ToggleChip>
      ))}
    </FilterGroup>
  </>
);

/** 고르면 바로 목록에 반영되는 조건 */
export const CompanyFilterPanel = ({ filter, industries, onChange }: Props) => (
  <div className="mb-6 rounded-3xl border border-gray-100 bg-white px-6 py-2">
    <RangeGroups filter={filter} onChange={onChange} />
    {(industries.length > 0 || filter.industry) && (
      <FilterGroup title="업종">
        <select
          aria-label="업종"
          value={filter.industry ?? ""}
          onChange={(e) =>
            onChange({ ...filter, industry: e.target.value || undefined })
          }
          className="h-9 w-full max-w-xs rounded-lg border border-gray-200 bg-white px-3 text-xs"
        >
          <option value="">전체</option>
          {/* 주소로 들어온 업종은 선택지에 없어도 남김 */}
          {[...new Set([...industries, filter.industry ?? ""])]
            .filter(Boolean)
            .map((industry) => (
              <option key={industry} value={industry}>
                {industry}
              </option>
            ))}
        </select>
      </FilterGroup>
    )}
    {isFiltered(filter) && (
      <div className="flex flex-wrap items-center justify-between gap-2 py-3">
        <p className="text-xs text-gray-500">
          값을 아직 모으지 못한 회사는 빠져요.
        </p>
        <button
          type="button"
          onClick={() => onChange({})}
          className="text-xs font-bold text-[#1f7f7b] underline"
        >
          조건 지우기
        </button>
      </div>
    )}
  </div>
);
