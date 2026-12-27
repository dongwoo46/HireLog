import type { ReactNode } from "react";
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
  REGIONS,
  SALES_RANGES,
} from "../../utils/jobSearchFilter";
import { ToggleChip } from "../common/ToggleChip";
import { DateFilter } from "./DateFilter";
import {
  EMPLOYEE_LABELS,
  INTEREST_LABELS,
  JOB_GROUP_LABELS,
  RATING_LABELS,
  REGION_LABELS,
  SALES_LABELS,
  salaryLabel,
  yearsLabel,
} from "./filterLabels";
import { COMPANY_DOMAIN_OPTIONS, inJobGroup } from "./filterOptions";

const YEARS = [0, 1, 2, 3, 4, 5, 6];
const SALARIES = [40_000_000, 50_000_000, 60_000_000, 70_000_000];
const MAX_OPTIONS = 12;

type ListKey =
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

const Group = ({
  title,
  note,
  children,
}: {
  title: string;
  note?: string;
  children: ReactNode;
}) => (
  <fieldset className="border-b border-gray-100 py-3.5 last:border-0">
    <legend className="float-left mb-2 w-full text-[13px] font-bold text-gray-900">
      {title}
    </legend>
    <div className="clear-both flex flex-wrap gap-1.5">{children}</div>
    {note && <p className="mt-2 text-xs text-gray-500">{note}</p>}
  </fieldset>
);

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
  const toggle = (value: string) => {
    const next = chosen.includes(value)
      ? chosen.filter((item) => item !== value)
      : [...chosen, value];
    onChange({ ...req, [field]: next.length > 0 ? next : undefined });
  };
  return options.map(({ value, label }) => (
    <ToggleChip
      key={value}
      selected={chosen.includes(value)}
      onClick={() => toggle(value)}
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
    <Group title="모집 상태">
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
    </Group>
  );
};

const MemberGroups = ({ req, onChange }: Props) => (
  <>
    <Group title="관심 회사">
      <ListChips
        req={req}
        onChange={onChange}
        field="interestLevels"
        options={labeled(INTEREST_LEVELS, INTEREST_LABELS)}
      />
    </Group>
    <Group title="내 평점">
      <ListChips
        req={req}
        onChange={onChange}
        field="ratings"
        options={labeled(RATING_FILTERS, RATING_LABELS)}
      />
    </Group>
  </>
);

/** 직군을 바꾸면 다른 직군의 직무가 남아 결과가 비지 않게 직무를 비움 */
const JobGroupGroup = ({ req, onChange }: Props) => (
  <Group title="직군">
    {[undefined, ...JOB_GROUPS].map((jobGroup) => (
      <ToggleChip
        key={jobGroup ?? "ALL"}
        selected={req.jobGroup === jobGroup}
        onClick={() => onChange({ ...req, jobGroup, positionNames: undefined })}
      >
        {jobGroup ? JOB_GROUP_LABELS[jobGroup] : "전체"}
      </ToggleChip>
    ))}
  </Group>
);

const PostingGroups = ({ req, onChange }: Props) => {
  const { isAuthenticated } = useAuthStore();
  const { position, techStack } = useSearchPickers();
  const list = { req, onChange };
  return (
    <>
      <JobGroupGroup {...list} />
      <Group title="직무">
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
      </Group>
      <Group title="내 연차" note="연차를 모르는 공고도 함께 보여요.">
        {YEARS.map((years) => (
          <ToggleChip
            key={years}
            selected={req.years === years}
            onClick={() =>
              onChange({
                ...req,
                years: req.years === years ? undefined : years,
              })
            }
          >
            {yearsLabel(years)}
          </ToggleChip>
        ))}
      </Group>
      {isAuthenticated && (
        <Group title="나와 맞는지">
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
        </Group>
      )}
      <Group title="지역">
        <ListChips
          {...list}
          field="regions"
          options={labeled(REGIONS, REGION_LABELS)}
        />
      </Group>
      <Group title="기술">
        <PickerInput picker={techStack} label="기술 검색" />
        <ListChips
          {...list}
          field="techStacks"
          options={pickerOptions(techStack.options, req.techStacks)}
        />
      </Group>
    </>
  );
};

const CompanyGroups = ({ req, onChange }: Props) => (
  <>
    <Group title="회사 도메인">
      <ListChips
        req={req}
        onChange={onChange}
        field="domains"
        options={COMPANY_DOMAIN_OPTIONS}
      />
    </Group>
    <Group title="회사 규모">
      <ListChips
        req={req}
        onChange={onChange}
        field="employees"
        options={labeled(EMPLOYEE_RANGES, EMPLOYEE_LABELS)}
      />
    </Group>
    <Group title="매출">
      <ListChips
        req={req}
        onChange={onChange}
        field="sales"
        options={labeled(SALES_RANGES, SALES_LABELS)}
      />
    </Group>
    <Group
      title="평균 연봉"
      note="회사 조건을 고르면 그 값을 아직 모으지 못한 공고는 빠져요."
    >
      {SALARIES.map((salary) => (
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
    </Group>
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
      <Group
        title="등록일"
        note={
          isDateRangeInvalid(req) ? "시작일이 종료일보다 늦어요." : undefined
        }
      >
        <DateFilter req={req} onChange={onChange} />
      </Group>
    </div>
  );
};
