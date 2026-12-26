import { COMPANY_SIZE_LABELS } from "../../types/jobSummary";
import type { CompanySizeType } from "../../types/jobSummary";

export const COMPANY_DOMAIN_OPTIONS = [
  { value: "FINTECH", label: "핀테크" },
  { value: "E_COMMERCE", label: "이커머스" },
  { value: "FOOD_DELIVERY", label: "배달/음식" },
  { value: "LOGISTICS", label: "물류/배송" },
  { value: "MOBILITY", label: "모빌리티" },
  { value: "HEALTHCARE", label: "헬스케어" },
  { value: "EDTECH", label: "에듀테크" },
  { value: "GAME", label: "게임" },
  { value: "MEDIA_CONTENT", label: "미디어/콘텐츠" },
  { value: "SOCIAL_COMMUNITY", label: "소셜/커뮤니티" },
  { value: "TRAVEL_ACCOMMODATION", label: "여행/숙박" },
  { value: "REAL_ESTATE", label: "부동산" },
  { value: "HR_RECRUITING", label: "HR/채용" },
  { value: "AD_MARKETING", label: "광고/마케팅" },
  { value: "AI_ML", label: "AI/ML" },
  { value: "CLOUD_INFRA", label: "클라우드/인프라" },
  { value: "SECURITY", label: "보안" },
  { value: "ENTERPRISE_SW", label: "엔터프라이즈 SW" },
  { value: "BLOCKCHAIN_CRYPTO", label: "블록체인/크립토" },
  { value: "MANUFACTURING_IOT", label: "제조/IoT" },
  { value: "PUBLIC_SECTOR", label: "공공" },
  { value: "OTHER", label: "기타" },
] as const;

export const COMPANY_SIZE_OPTIONS = (
  Object.entries(COMPANY_SIZE_LABELS) as [CompanySizeType, string][]
).map(([value, label]) => ({ value, label }));
