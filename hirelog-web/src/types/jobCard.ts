import type { TechPractice } from "./comparison";
import type { CompanyMetricView } from "./jobSummary";

/** EXCLUDED 는 목록에서 숨기고 더 모으지 않음 */
export type CompanyInterestLevel =
  | "TOP"
  | "INTERESTED"
  | "WATCHING"
  | "EXCLUDED";

export type ApplyIntent = "APPLY_NOW" | "CONSIDER" | "NO";

export type RatingSource = "DIRECT" | "FIRST_ROUND";

export type RatingAspect =
  | "WORK"
  | "TECH"
  | "DIRECTION"
  | "DOMAIN"
  | "COMPANY"
  | "CULTURE"
  | "FAME"
  | "WORK_STYLE"
  | "CAREER_VALUE"
  | "PAY"
  | "GROWTH"
  | "SCALE"
  | "ROLE"
  | "DOCUMENT"
  | "ASSIGNMENT"
  | "INTERVIEW";

export interface JobRating {
  total: number;
  aspects: Partial<Record<RatingAspect, number>>;
  /** 값은 components/jobs/rating/ratingOptions.ts 의 이유 코드 */
  reasons: Partial<Record<RatingAspect, string[]>>;
  applyIntent?: ApplyIntent | null;
  note?: string | null;
  source: RatingSource;
}

/** 카드에 보이는 회사. 모르는 값은 비어 있음 */
export interface CompanyBriefView {
  id: number;
  name: string;
  intro?: string | null;
  domain?: string | null;
  metrics: CompanyMetricView[];
  salesGrowthPercent?: number | null;
  employeeGrowth?: { percent: number; months: number } | null;
}

/** 내 기준과 공고를 견준 근거. 견줄 값이 없으면 비어 있음 */
export interface JobJudgement {
  matchedSkills: string[];
  /** 0 이면 맞음, 음수면 모자란 연차, 양수면 상한을 넘은 연차 */
  yearsGap?: number | null;
  wantedDomain?: boolean | null;
  salaryDiff?: number | null;
  employeesRatio?: number | null;
  salesRatio?: number | null;
}

/** 공고를 비교할 내 기준 */
export interface JobPreference {
  skills: string[];
  wantedDomains: string[];
  avoidedDomains: string[];
  /** 읽기만 함. 바꾸기는 current-company API */
  currentCompanyProfileId?: number | null;
  /** 원 단위 */
  baseSalary?: number | null;
  /** 지금 회사에서 하고 있는 것 */
  currentTechPractices: TechPractice[];
}

/** 공고를 보거나 연 화면. DIRECT 는 주소로 바로 엶 */
export type JobScreen =
  | "LIST"
  | "RATING"
  | "MAIN"
  | "MY_JOBS"
  | "DETAIL"
  | "DIRECT";

export interface JobEvent {
  jobSummaryId: number;
  screen: JobScreen;
  kind: "SHOWN" | "OPENED" | "SOURCE_OPENED";
  position?: number;
  sortBy?: string;
  filtered?: boolean;
}
