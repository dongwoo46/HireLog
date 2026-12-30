import type {
  CompanyInfoView,
  CompanyMetricView,
  EmployeeRange,
  SalesRange,
} from "./jobSummary";

/** 회사 목록 거르기. 값이 없는 항목은 거르지 않음 */
export interface CompanyFilter {
  employees?: EmployeeRange[];
  sales?: SalesRange[];
  minSalary?: number;
  industry?: string;
}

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

/** 한 결산의 직원 수와 1인 평균 급여(원) */
export interface CompanyStaffView {
  baseDate: string;
  employees: number;
  averageSalary?: number | null;
}

/** 전자공시(DART) 사업보고서. finances 와 staff 는 최근 결산부터 */
export interface CompanyDisclosureView {
  corporationName?: string | null;
  market?: string | null;
  stockCode?: string | null;
  finances: CompanyFinanceView[];
  staff: CompanyStaffView[];
  collectedAt: string;
}

/** 벤처 확인 한 번. type 은 벤처투자유형, 혁신성장유형, 연구개발유형, 예비벤처유형 */
export interface CompanyVentureCertificateView {
  type?: string | null;
  startsOn?: string | null;
  endsOn?: string | null;
  industry?: string | null;
  product?: string | null;
}

/** 벤처기업명단. certificates 는 나중에 받은 것부터 */
export interface CompanyVentureView {
  companyName?: string | null;
  address?: string | null;
  evidence: string[];
  certificates: CompanyVentureCertificateView[];
  listedOn?: string | null;
  collectedAt: string;
}

/** 회사 상세. 출처마다 따로 */
export interface CompanyProfileDetailView {
  id: number;
  name: string;
  wanted?: CompanyInfoView | null;
  /** 웹이 API 보다 먼저 배포되면 없음 */
  wantedStatus?: CompanySourceStatus;
  pension: CompanySourceView<CompanyPensionView>;
  corporation: CompanySourceView<CompanyCorporationView>;
  /** 웹이 API 보다 먼저 배포되면 없음 */
  disclosure?: CompanySourceView<CompanyDisclosureView>;
  venture?: CompanySourceView<CompanyVentureView>;
  estimate?: CompanySalaryEstimateView | null;
}
