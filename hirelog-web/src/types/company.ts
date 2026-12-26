import type { CompanyInfoView, CompanyMetricView } from "./jobSummary";

export type CompanySourceStatus = "PENDING" | "FAILED" | "FETCHED" | "NO_MATCH";

/** 정부 출처 하나. data 가 없으면 status 와 reason 이 까닭 */
export interface CompanySourceView<T> {
  status: CompanySourceStatus;
  reason?: string | null;
  data?: T | null;
}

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

/** 한 결산의 재무(원). consolidated 가 false 면 별도 재무제표, 없으면 모르는 구분 */
export interface CompanyFinanceView {
  baseDate: string;
  consolidated?: boolean | null;
  sales?: number | null;
  operatingProfit?: number | null;
  netProfit?: number | null;
}

/** 금융위에 등록된 법인. finances 는 최근 연도부터 */
export interface CompanyCorporationView {
  corporationName?: string | null;
  representative?: string | null;
  market?: string | null;
  foundedOn?: string | null;
  address?: string | null;
  employees?: number | null;
  averageSalary?: number | null;
  finances: CompanyFinanceView[];
  collectedAt: string;
}

/** 회사 상세. 출처마다 따로 */
export interface CompanyProfileDetailView {
  id: number;
  name: string;
  wanted?: CompanyInfoView | null;
  pension: CompanySourceView<CompanyPensionView>;
  corporation: CompanySourceView<CompanyCorporationView>;
  estimate?: CompanySalaryEstimateView | null;
}
