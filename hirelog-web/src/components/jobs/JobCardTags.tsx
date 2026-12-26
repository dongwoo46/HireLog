import { COMPANY_SIZE_LABELS, isKnownValue } from "../../types/jobSummary";
import type { JobSummaryView } from "../../types/jobSummary";
import { DOMAIN_LABELS } from "./domainLabels";

const toDomainLabel = (value?: string) =>
  value ? (DOMAIN_LABELS[value] ?? value) : "-";
const toSizeLabel = (value?: string) =>
  value
    ? (COMPANY_SIZE_LABELS[value as keyof typeof COMPANY_SIZE_LABELS] ?? value)
    : "-";

interface Props {
  summary: JobSummaryView;
}

export const JobCardTags = ({ summary }: Props) => (
  <div className="mb-3 flex flex-wrap gap-1.5 sm:mb-4 sm:gap-2">
    {summary.closed && (
      <span className="rounded-full bg-gray-200 px-2 py-0.5 text-[10px] font-semibold text-gray-600 sm:px-2.5 sm:text-xs">
        마감
      </span>
    )}
    <span className="rounded-full bg-[#4CDFD5]/15 px-2 py-0.5 text-[10px] font-semibold text-[#2ca9a1] sm:px-2.5 sm:text-xs">
      {summary.careerType === "NEW"
        ? "신입"
        : summary.careerType === "EXPERIENCED"
          ? "경력"
          : "무관"}
    </span>
    {isKnownValue(summary.companyDomain) && (
      <span className="rounded-full bg-indigo-50 px-2 py-0.5 text-[10px] font-medium text-indigo-600 sm:px-2.5 sm:text-xs">
        {toDomainLabel(summary.companyDomain)}
      </span>
    )}
    {isKnownValue(summary.companySize) && (
      <span className="rounded-full bg-amber-50 px-2 py-0.5 text-[10px] font-medium text-amber-700 sm:px-2.5 sm:text-xs">
        {toSizeLabel(summary.companySize)}
      </span>
    )}
  </div>
);

export const JobCardTechStack = ({ summary }: Props) => (
  <div className="flex flex-wrap gap-1.5 sm:gap-2">
    {(summary.techStackParsed || []).slice(0, 2).map((tech, idx) => (
      <span
        key={idx}
        className="rounded-md border border-gray-100 bg-gray-50 px-1.5 py-0.5 text-[10px] text-gray-600 sm:px-2 sm:py-1 sm:text-xs"
      >
        {tech}
      </span>
    ))}

    {(summary.techStackParsed?.length || 0) > 2 && (
      <span className="rounded-md border border-gray-100 bg-white px-1.5 py-0.5 text-[10px] font-medium text-gray-500 sm:px-2 sm:py-1 sm:text-xs">
        +{(summary.techStackParsed?.length || 0) - 2}
      </span>
    )}

    {(!summary.techStackParsed || summary.techStackParsed.length === 0) && (
      <span className="rounded-md border border-dashed border-gray-200 bg-white px-1.5 py-0.5 text-[10px] text-gray-400 sm:px-2 sm:py-1 sm:text-xs">
        기술스택 정보 없음
      </span>
    )}
  </div>
);
