import type { ReactNode } from "react";
import { useJobPreference } from "../../hooks/useJobPreference";
import type { JobPreference } from "../../types/jobCard";
import { TECH_PRACTICE_LABELS } from "../../utils/comparison";
import type { TechPractice } from "../../types/comparison";
import { ToggleChip } from "../common/ToggleChip";
import { COMPANY_DOMAIN_OPTIONS } from "../jobs/filterOptions";
import { CurrentCompanyField } from "./CurrentCompanyField";
import { SkillField } from "./SkillField";

const WON_PER_MAN = 10_000;

interface FieldProps {
  title: string;
  hint?: string;
  children: ReactNode;
}

const Field = ({ title, hint, children }: FieldProps) => (
  <section>
    <h3 className="text-sm font-bold text-gray-900">{title}</h3>
    {hint && <p className="mt-0.5 text-xs text-gray-500">{hint}</p>}
    <div className="mt-2.5">{children}</div>
  </section>
);

interface EditProps {
  preference: JobPreference;
  onChange: (preference: JobPreference) => void;
}

/** 한 도메인을 원하는 쪽과 피하는 쪽에 함께 둘 수 없음 */
const DomainChips = ({
  preference,
  onChange,
  field,
  opposite,
}: EditProps & {
  field: "wantedDomains" | "avoidedDomains";
  opposite: "wantedDomains" | "avoidedDomains";
}) => {
  const toggle = (value: string) => {
    const chosen = preference[field];
    onChange({
      ...preference,
      [field]: chosen.includes(value)
        ? chosen.filter((item) => item !== value)
        : [...chosen, value],
      [opposite]: preference[opposite].filter((item) => item !== value),
    });
  };
  return (
    <div className="flex flex-wrap gap-1.5">
      {COMPANY_DOMAIN_OPTIONS.map(({ value, label }) => (
        <ToggleChip
          key={value}
          selected={preference[field].includes(value)}
          onClick={() => toggle(value)}
        >
          {label}
        </ToggleChip>
      ))}
    </div>
  );
};

const DomainFields = (props: EditProps) => (
  <>
    <Field title="원하는 도메인">
      <DomainChips {...props} field="wantedDomains" opposite="avoidedDomains" />
    </Field>
    <Field title="피하고 싶은 도메인">
      <DomainChips {...props} field="avoidedDomains" opposite="wantedDomains" />
    </Field>
  </>
);

const PracticeChips = ({ preference, onChange }: EditProps) => {
  const chosen = preference.currentTechPractices;
  const toggle = (value: TechPractice) =>
    onChange({
      ...preference,
      currentTechPractices: chosen.includes(value)
        ? chosen.filter((item) => item !== value)
        : [...chosen, value],
    });
  return (
    <div className="flex flex-wrap gap-1.5">
      {(Object.keys(TECH_PRACTICE_LABELS) as TechPractice[]).map((value) => (
        <ToggleChip
          key={value}
          selected={chosen.includes(value)}
          onClick={() => toggle(value)}
        >
          {TECH_PRACTICE_LABELS[value]}
        </ToggleChip>
      ))}
    </div>
  );
};

const SalaryField = ({ preference, onChange }: EditProps) => (
  <label className="flex items-center gap-2 text-sm text-gray-700">
    <input
      type="number"
      inputMode="numeric"
      min={1}
      aria-label="비교할 연봉(만원)"
      value={preference.baseSalary ? preference.baseSalary / WON_PER_MAN : ""}
      onChange={(e) =>
        onChange({
          ...preference,
          baseSalary: Math.max(0, Number(e.target.value)) * WON_PER_MAN || null,
        })
      }
      className="h-10 w-32 rounded-lg border border-gray-200 px-3 text-right outline-none focus:border-[#3FB6B2]"
    />
    만원
  </label>
);

/** 공고 카드에서 비교에 쓰는 내 기준. 나만 봄 */
export const JobPreferenceSection = () => {
  const { preference, setPreference, hasFailed, isSaving, save } =
    useJobPreference();

  return (
    <div className="space-y-7 rounded-3xl border border-[#4CDFD5]/20 bg-white p-6 shadow-sm sm:p-10">
      <div>
        <h2 className="text-lg font-bold text-gray-900">내 기준</h2>
        <p className="mt-1 text-sm text-gray-500">
          공고 카드에서 나와 맞는지, 지금보다 나은지 견줄 때 써요. 나만 볼 수
          있어요.
        </p>
      </div>
      {!preference && (
        <p className="text-sm text-gray-500">
          {hasFailed
            ? "내 기준을 불러오지 못했어요. 잠시 뒤에 다시 열어 주세요."
            : "불러오는 중이에요."}
        </p>
      )}
      {preference && (
        <>
          <Field title="내 기술" hint="연차는 위의 «정보 수정»에서 바꿔요.">
            <SkillField
              skills={preference.skills}
              onChange={(skills) => setPreference({ ...preference, skills })}
            />
          </Field>
          <Field
            title="우리 회사"
            hint="공고 회사와 견줄 때 써요. 고르면 바로 저장돼요."
          >
            <CurrentCompanyField />
          </Field>
          <Field
            title="우리 회사에서 하고 있는 것"
            hint="고르지 않은 것이 공고에 있으면 «새로 해 볼 경험»으로 보여 드려요."
          >
            <PracticeChips preference={preference} onChange={setPreference} />
          </Field>
          <Field
            title="비교할 연봉"
            hint="적으면 지금 회사의 평균 연봉 대신 이 값과 견줘요."
          >
            <SalaryField preference={preference} onChange={setPreference} />
          </Field>
          <DomainFields preference={preference} onChange={setPreference} />
          <button
            type="button"
            disabled={isSaving}
            onClick={() => save(preference)}
            className="min-h-11 rounded-xl bg-[#4CDFD5] px-6 text-sm font-bold text-[#083a37] disabled:opacity-60"
          >
            {isSaving ? "저장하는 중" : "내 기준 저장"}
          </button>
        </>
      )}
    </div>
  );
};
