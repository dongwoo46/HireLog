import { COMPANY_SIZE_LABELS, isKnownValue } from "../../types/jobSummary";
import type { JobSummaryView } from "../../types/jobSummary";
import { Link } from "react-router-dom";
import { openingPath } from "../../utils/jobOpening";
import { CompanyNameLink } from "./CompanyNameLink";

const CAREER_TYPE_LABELS: Record<string, string> = {
  NEW: "신입",
  EXPERIENCED: "경력",
  ANY: "무관",
};

const COMPANY_DOMAIN_LABELS: Record<string, string> = {
  FINTECH: "핀테크",
  E_COMMERCE: "이커머스",
  FOOD_DELIVERY: "배달/음식",
  LOGISTICS: "물류/배송",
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

interface Props {
  jd: JobSummaryView;
  isUnsaving: boolean;
  onUnsave: (id: number) => void;
}

const MyJobTags = ({ jd }: { jd: JobSummaryView }) => (
  <div className="mt-2 flex flex-wrap gap-1.5">
    <span className="rounded-full bg-gray-100 px-2 py-0.5 text-[11px] font-semibold text-gray-600">
      {CAREER_TYPE_LABELS[jd.careerType] ?? jd.careerType}
    </span>
    {isKnownValue(jd.companyDomain) && (
      <span className="rounded-full bg-emerald-50 px-2 py-0.5 text-[11px] font-semibold text-emerald-700">
        {COMPANY_DOMAIN_LABELS[jd.companyDomain] ?? jd.companyDomain}
      </span>
    )}
    {isKnownValue(jd.companySize) && (
      <span className="rounded-full bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
        {COMPANY_SIZE_LABELS[
          jd.companySize as keyof typeof COMPANY_SIZE_LABELS
        ] ?? jd.companySize}
      </span>
    )}
  </div>
);

export const MyJobItem = ({ jd, isUnsaving, onUnsave }: Props) => (
  <div className="rounded-xl border border-gray-100 p-4 transition hover:border-[#3FB6B2]/30 hover:bg-[#3FB6B2]/5">
    <CompanyNameLink summary={jd} className="text-sm font-bold text-gray-900" />
    <Link to={openingPath(jd.id, { screen: "MY_JOBS" })} className="block">
      <p className="mt-1 text-xs text-gray-500">{jd.brandPositionName}</p>
      <MyJobTags jd={jd} />
      <p className="mt-2 text-[11px] text-gray-400">
        {jd.createdAt ? new Date(jd.createdAt).toLocaleDateString() : ""}
      </p>
    </Link>
    <div className="mt-3 flex justify-end">
      <button
        type="button"
        onClick={() => onUnsave(jd.id)}
        disabled={isUnsaving}
        className="rounded-lg border border-gray-200 px-3 py-1.5 text-xs font-semibold text-gray-700 transition hover:border-red-200 hover:bg-red-50 hover:text-red-600 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {isUnsaving ? "처리 중..." : "저장 취소"}
      </button>
    </div>
  </div>
);
