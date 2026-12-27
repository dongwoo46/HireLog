import type { CompanyMetricView } from "./jobSummary";

/** 회사가 하고 있는 개발 방식. API 의 TechPractice 와 같은 코드 */
export type TechPractice =
  | "MSA"
  | "LARGE_TRAFFIC"
  | "MESSAGE_QUEUE"
  | "CONTAINER_ORCHESTRATION"
  | "REALTIME"
  | "DISTRIBUTED_STORAGE"
  | "CI_CD"
  | "OBSERVABILITY"
  | "TEST_AND_REVIEW"
  | "DATA_PIPELINE";

export type VentureMark = "CERTIFIED" | "EXPIRED" | "NOT_LISTED";

/** 비교표의 한 회사. 모르는 값은 비어 있음 */
export interface ComparedCompanyView {
  id: number;
  name: string;
  metrics: CompanyMetricView[];
  salesGrowthPercent?: number | null;
  employeeGrowth?: { percent: number; months: number } | null;
  turnover?: { hired: number; left: number; months: number } | null;
  domain?: string | null;
  foundedYear?: number | null;
  address?: string | null;
  venture?: VentureMark | null;
}

export interface ComparedPractice {
  practice: TechPractice;
  sentence: string;
  /** 지금 회사에서 하고 있다고 고른 것 */
  have: boolean;
}

export interface JobComparisonView {
  mine?: ComparedCompanyView | null;
  theirs?: ComparedCompanyView | null;
  /** 등록한 지금 회사를 아직 모으지 못함 */
  waiting: boolean;
  /** 다 찾아봤지만 우리 회사의 값이 없음 */
  notFound: boolean;
  baseSalary?: number | null;
  salaryDiff?: number | null;
  employeesRatio?: number | null;
  salesRatio?: number | null;
  newSkills: string[];
  sharedSkills: string[];
  practices: ComparedPractice[];
  scaleSentences: string[];
}

export type CompanyDataSource = "WANTED" | "NPS" | "FSC" | "DART" | "VENTURE";

export interface CurrentCompanySourceView {
  source: CompanyDataSource;
  status: "PENDING" | "FETCHED" | "NO_MATCH" | "FAILED";
  reason?: string | null;
}

/** 지금 회사와 출처마다 모은 상태 */
export interface CurrentCompanyView {
  /** 수집기가 프로필을 만든 회사만 */
  companyProfileId?: number | null;
  /** 직접 등록한 원티드 회사 번호 */
  externalId?: string | null;
  name?: string | null;
  formerName?: string | null;
  sources: CurrentCompanySourceView[];
  /** 국민연금에서 고른 사업장의 주소 */
  address?: string | null;
}

/** 국민연금 가입 사업장. businessNo 는 공개되는 앞 6자리 */
export interface PensionWorkplace {
  name: string;
  businessNo: string;
  address: string;
}

export interface PensionWorkplaceSearch {
  workplaces: PensionWorkplace[];
  /** 이름이 흔해 읽지 않음 */
  tooMany: boolean;
}

/** 모은 회사 번호, 원티드 주소, 국민연금 사업장 중 하나만 보냄 */
export type CurrentCompanyChoice =
  | { companyProfileId: number }
  | { wantedAddress: string; formerName?: string }
  | { workplace: PensionWorkplace };
