import type { CompanyInfoView, CompanyMetricView } from "./jobSummary";

export type CompanySourceStatus = "PENDING" | "FAILED" | "FETCHED" | "NO_MATCH";

/** 회사 목록의 한 줄 */
export interface CompanyProfileListView {
  id: number;
  name: string;
  industry?: string | null;
  summary: CompanyMetricView[];
}

export interface CompanyPensionMonthView {
  /** 예: 2026-11 */
  month: string;
  employees: number;
  hired: number;
  left: number;
}

/** 국민연금 가입 사업장. months 는 최근 달부터 */
export interface CompanyPensionView {
  workplaceName?: string | null;
  address?: string | null;
  industry?: string | null;
  evidence: string[];
  months: CompanyPensionMonthView[];
  collectedAt: string;
}

/** 국민연금 고지금액으로 계산한 추정 연봉 */
export interface CompanySalaryEstimateView {
  salary: number;
  month: string;
  employees: number;
  amount: number;
  ratePercent: string;
}

/** 회사 상세. 출처마다 따로 */
export interface CompanyProfileDetailView {
  id: number;
  name: string;
  wanted?: CompanyInfoView | null;
  pension?: CompanyPensionView | null;
  pensionStatus: CompanySourceStatus;
  pensionReason?: string | null;
  estimate?: CompanySalaryEstimateView | null;
}
