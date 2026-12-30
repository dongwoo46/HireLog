import {
  useSearchPickers,
  type SearchPicker,
} from "../../hooks/useSearchPickers";
import { useAuthStore } from "../../store/authStore";
import type { JobSummarySearchReq } from "../../types/jobSummary";
import { positionLabelOf } from "../../types/jobSummary";
import {
  EMPLOYEE_RANGES,
  INTEREST_LEVELS,
  isDateRangeInvalid,
  JOB_GROUPS,
  RATING_FILTERS,
  RECOMMEND_LEVELS,
  REGIONS,
  SALES_RANGES,
  toggled,
  withJobGroup,
  withPickedYears,
} from "../../utils/jobSearchFilter";
import { LEVEL_LABELS } from "../../utils/recommendation";
import { FilterGroup } from "../common/FilterGroup";
import { ToggleChip } from "../common/ToggleChip";
import { DateFilter } from "./DateFilter";
import {
  EMPLOYEE_LABELS,
  INTEREST_LABELS,
  JOB_GROUP_LABELS,
  RATING_LABELS,
  REGION_LABELS,
  SALARY_OPTIONS,
  SALES_LABELS,
  salaryLabel,
  yearsLabel,
} from "./filterLabels";
import { COMPANY_DOMAIN_OPTIONS, inJobGroup } from "./filterOptions";

const YEARS = [0, 1, 2, 3, 4, 5, 6];
const MAX_OPTIONS = 12;

type ListKey =
  | "recommendLevels"
  | "interestLevels"
  | "ratings"
  | "positionNames"
  | "regions"
  | "techStacks"
  | "domains"
  | "employees"
  | "sales";

interface Props {
  req: JobSummarySearchReq;
  onChange: (req: JobSummarySearchReq) => void;
}

const ListChips = ({
  req,
  onChange,
  field,
  options,
}: Props & {
  field: ListKey;
  options: readonly { value: string; label: string }[];
}) => {
  const chosen = (req[field] as string[] | undefined) ?? [];
  return options.map(({ value, label }) => (
    <ToggleChip
      key={value}
      selected={chosen.includes(value)}
      onClick={() => onChange({ ...req, [field]: toggled(chosen, value) })}
    >
      {label}
    </ToggleChip>
  ));
};

const labeled = (values: readonly string[], labels: Record<string, string>) =>
  values.map((value) => ({ value, label: labels[value] }));

/** 고른 값은 검색 결과에 없어도 앞에 남김 */
const pickerOptions = (
  options: SearchPicker["options"],
  chosen: string[] = [],
  labelOf = (name: string) => name,
) =>
  [...new Set([...chosen, ...options.map(({ name }) => name)])]
    .slice(0, Math.max(MAX_OPTIONS, chosen.length))
    .map((value) => ({ value, label: labelOf(value) }));

const PickerInput = ({
  picker,
  label,
}: {
  picker: SearchPicker;
  label: string;
}) => (
  <input
    type="search"
    aria-label={label}
    placeholder={label}
    value={picker.query}
    onChange={(e) => picker.setQuery(e.target.value)}
    className="mb-0.5 h-9 w-full rounded-lg border border-gray-200 px-3 text-xs outline-none focus:border-[#3FB6B2]"
  />
);

const StatusGroup = ({ req, onChange }: Props) => {
  const { postingStatus, deadline } = req;
  const options = [
    { label: "전체", postingStatus: undefined, deadline: undefined },
    { label: "모집 중", postingStatus: "OPEN", deadline: undefined },
    { label: "7일 안 마감", postingStatus: "OPEN", deadline: "WITHIN_7_DAYS" },
    { label: "상시채용", postingStatus: "OPEN", deadline: "OPEN_ENDED" },
  ] as const;
  return (
    <FilterGroup title="모집 상태">
      {options.map(({ label, ...status }) => (
        <ToggleChip
          key={label}
          selected={
            status.deadline === deadline &&
            (status.deadline !== undefined ||
              status.postingStatus === postingStatus)
          }
          onClick={() => onChange({ ...req, ...status })}
        >
          {label}
        </ToggleChip>
      ))}
    </FilterGroup>
  );
};

const MemberGroups = ({ req, onChange }: Props) => (
  <>
    <FilterGroup title="추천 단계">
      <ListChips
        req={req}
        onChange={onChange}
        field="recommendLevels"
        options={labeled(RECOMMEND_LEVELS, LEVEL_LABELS)}
      />
    </FilterGroup>
    <FilterGroup title="관심 회사">
      <ListChips
        req={req}
        onChange={onChange}
        field="interestLevels"
        options={labeled(INTEREST_LEVELS, INTEREST_LABELS)}
      />
    </FilterGroup>
    <FilterGroup title="내 평점">
      <ListChips
        req={req}
        onChange={onChange}
        field="ratings"
        options={labeled(RATING_FILTERS, RATING_LABELS)}
      />
    </FilterGroup>
  </>
);

const JobGroupGroup = ({ req, onChange }: Props) => (
  <FilterGroup title="직군">
    {[undefined, ...JOB_GROUPS].map((jobGroup) => (
      <ToggleChip
        key={jobGroup ?? "ALL"}
        selected={req.jobGroup === jobGroup}
        onClick={() => onChange(withJobGroup(req, jobGroup))}
      >
        {jobGroup ? JOB_GROUP_LABELS[jobGroup] : "전체"}
      </ToggleChip>
    ))}
  </FilterGroup>
);

const inYears = ({ years, yearsTo }: JobSummarySearchReq, value: number) =>
  yearsTo === undefined
    ? years === value
    : value >= (years ?? 0) && value <= yearsTo;

const YearsGroup = ({ req, onChange }: Props) => (
  <FilterGroup
    title="내 연차"
    note="두 개를 누르면 그 구간으로 찾아요. 연차를 모르는 공고도 함께 보여요."
  >
    {YEARS.map((years) => (
      <ToggleChip
        key={years}
        selected={inYears(req, years)}
        onClick={() => onChange(withPickedYears(req, years))}
      >
        {yearsLabel(years)}
      </ToggleChip>
    ))}
  </FilterGroup>
);

const PostingGroups = ({ req, onChange }: Props) => {
  const { isAuthenticated } = useAuthStore();
  const { position, techStack } = useSearchPickers();
  const list = { req, onChange };
  return (
    <>
      <JobGroupGroup {...list} />
      <FilterGroup title="직무">
        <ListChips
          {...list}
          field="positionNames"
          options={pickerOptions(
            position.options.filter((item) => inJobGroup(item, req.jobGroup)),
            req.positionNames,
            positionLabelOf,
          )}
        />
        <PickerInput picker={position} label="직무 검색" />
      </FilterGroup>
      <YearsGroup {...list} />
      {isAuthenticated && (
        <FilterGroup title="나와 맞는지">
          <ToggleChip
            selected={req.matchesMySkills ?? false}
            onClick={() =>
              onChange({
                ...req,
                matchesMySkills: req.matchesMySkills ? undefined : true,
              })
            }
          >
            내 기술과 3개 이상 겹침
          </ToggleChip>
          <ToggleChip
            selected={req.matchesMyYears ?? false}
            onClick={() =>
              onChange({
                ...req,
                matchesMyYears: req.matchesMyYears ? undefined : true,
              })
            }
          >
            내 연차에 맞음
          </ToggleChip>
        </FilterGroup>
      )}
      <FilterGroup title="지역">
        <ListChips
          {...list}
          field="regions"
          options={labeled(REGIONS, REGION_LABELS)}
        />
      </FilterGroup>
      <FilterGroup title="기술">
        <PickerInput picker={techStack} label="기술 검색" />
        <ListChips
          {...list}
          field="techStacks"
          options={pickerOptions(techStack.options, req.techStacks)}
        />
      </FilterGroup>
    </>
  );
};

const CompanyGroups = ({ req, onChange }: Props) => (
  <>
    <FilterGroup title="회사 도메인">
      <ListChips
        req={req}
        onChange={onChange}
        field="domains"
        options={COMPANY_DOMAIN_OPTIONS}
      />
    </FilterGroup>
    <FilterGroup title="회사 규모">
      <ListChips
        req={req}
        onChange={onChange}
        field="employees"
        options={labeled(EMPLOYEE_RANGES, EMPLOYEE_LABELS)}
      />
    </FilterGroup>
    <FilterGroup title="매출">
      <ListChips
        req={req}
        onChange={onChange}
        field="sales"
        options={labeled(SALES_RANGES, SALES_LABELS)}
      />
    </FilterGroup>
    <FilterGroup
      title="평균 연봉"
      note="회사 조건을 고르면 그 값을 아직 모으지 못한 공고는 빠져요."
    >
      {SALARY_OPTIONS.map((salary) => (
        <ToggleChip
          key={salary}
          selected={req.minSalary === salary}
          onClick={() =>
            onChange({
              ...req,
              minSalary: req.minSalary === salary ? undefined : salary,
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
export const JobFilterPanel = ({ req, onChange }: Props) => {
  const { isAuthenticated } = useAuthStore();
  return (
    <div>
      <StatusGroup req={req} onChange={onChange} />
      {isAuthenticated && <MemberGroups req={req} onChange={onChange} />}
      <PostingGroups req={req} onChange={onChange} />
      <CompanyGroups req={req} onChange={onChange} />
      <FilterGroup
        title="등록일"
        note={
          isDateRangeInvalid(req) ? "시작일이 종료일보다 늦어요." : undefined
        }
      >
        <DateFilter req={req} onChange={onChange} />
      </FilterGroup>
    </div>
  );
};
