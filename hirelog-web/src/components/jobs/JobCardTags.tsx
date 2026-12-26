import { COMPANY_SIZE_LABELS, isKnownValue } from "../../types/jobSummary";
import type { JobSummaryView } from "../../types/jobSummary";

const DOMAIN_LABELS: Record<string, string> = {
  FINTECH: "핀테크",
  E_COMMERCE: "이커머스",
  FOOD_DELIVERY: "푸드/배달",
  LOGISTICS: "물류/유통",
  MOBILITY: "모빌리티",
  HEALTHCARE: "헬스케어",
  EDTECH: "에듀테크",
  GAME: "게임",
  MEDIA_CONTENT: "미디어/콘텐츠",
  SOCIAL_COMMUNITY: "소셜/커뮤니티",
  TRAVEL_ACCOMMODATION: "여행/숙박",
  REAL_ESTATE: "부동산",
  HR_RECRUITING: "HR/채용",
  AD_MARKETING: "광고/마케팅",
  AI_ML: "AI/ML",
  CLOUD_INFRA: "클라우드/인프라",
  SECURITY: "보안",
  ENTERPRISE_SW: "엔터프라이즈 SW",
  BLOCKCHAIN_CRYPTO: "블록체인/크립토",
  MANUFACTURING_IOT: "제조/IoT",
  PUBLIC_SECTOR: "공공",
  OTHER: "기타",
};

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
