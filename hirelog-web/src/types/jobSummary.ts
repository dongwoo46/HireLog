import type {
  CompanyBriefView,
  CompanyInterestLevel,
  JobJudgement,
  JobRating,
} from "./jobCard";
import type {
  RankingView,
  RecommendCategory,
  RecommendLevel,
  Recommendation,
} from "./recommendation";

export type CareerType = "NEW" | "EXPERIENCED" | "BOTH" | "ANY" | "UNKNOWN";

export type CompanySizeType =
  | "SEED"
  | "EARLY_STARTUP"
  | "GROWTH_STARTUP"
  | "SCALE_UP"
  | "MID_SIZED"
  | "LARGE_CORP"
  | "FOREIGN_CORP"
  | "UNKNOWN";

export const COMPANY_SIZE_LABELS: Record<CompanySizeType, string> = {
  SEED: "시드 스타트업",
  EARLY_STARTUP: "초기 스타트업",
  GROWTH_STARTUP: "성장 스타트업",
  SCALE_UP: "스케일업",
  MID_SIZED: "중소/중견기업",
  LARGE_CORP: "대기업",
  FOREIGN_CORP: "외국계",
  UNKNOWN: "확인 불가",
};
export type MemberJobSummarySaveType = "SAVED" | "APPLY" | "UNSAVED";

export type PostingStatus = "OPEN" | "CLOSED";

export type DeadlineFilter = "WITHIN_7_DAYS" | "OPEN_ENDED";
export type JobGroup = "DEVELOPMENT" | "PLANNING";
export type JobRegion = "SEOUL" | "GYEONGGI" | "REMOTE";
export type RatingFilter = "UNRATED" | "HIGH" | "MIDDLE" | "LOW";
export type EmployeeRange = "UNDER_50" | "FROM_50" | "FROM_300" | "FROM_1000";
export type SalesRange = "UNDER_10B" | "FROM_10B" | "FROM_100B";

export interface JobSummarySearchReq {
  keyword?: string;
  careerType?: CareerType;
  careerTypes?: CareerType[];

  // ID Filters
  brandId?: number;
  companyId?: number;
  positionId?: number;
  brandPositionId?: number;
  positionCategoryId?: number;
  brandIds?: number[];
  companyIds?: number[];
  positionIds?: number[];
  brandPositionIds?: number[];
  positionCategoryIds?: number[];

  // Name Filters
  brandName?: string;
  positionName?: string;
  brandPositionName?: string;
  positionCategoryName?: string;
  brandNames?: string[];
  positionNames?: string[];
  brandPositionNames?: string[];
  positionCategoryNames?: string[];

  techStacks?: string[];
  companyDomains?: string[];
  companySizes?: string[];

  // 등록일 범위 (yyyy-MM-dd, 양 끝 날짜 포함)
  createdFrom?: string;
  createdTo?: string;

  // 비우면 마감 공고까지 전체
  postingStatus?: PostingStatus;
  deadline?: DeadlineFilter;

  /** 이 연차로 지원할 수 있는 공고. yearsTo 가 있으면 구간의 시작 */
  years?: number;
  yearsTo?: number;
  jobGroup?: JobGroup;
  regions?: JobRegion[];
  matchesMySkills?: boolean;
  matchesMyYears?: boolean;
  interestLevels?: CompanyInterestLevel[];
  ratings?: RatingFilter[];
  domains?: string[];
  employees?: EmployeeRange[];
  sales?: SalesRange[];
  /** 원 단위 */
  minSalary?: number;

  sortBy?: string; // e.g., "CREATED_AT_DESC"
  /** 추천순에서 줄 세울 카테고리. 비우면 종합 */
  recommendCategory?: RecommendCategory;
  recommendLevels?: RecommendLevel[];
  cursor?: string;
  size?: number;
  isSaved?: boolean;
}

/** LLM 없이 수집한 공고의 빈 값(OTHER, UNKNOWN)은 표시하지 않음 */
export const isKnownValue = (value?: string): value is string =>
  !!value && value !== "OTHER" && value !== "UNKNOWN";

/** 직무의 화면 이름. 분류하지 못한 공고는 UNKNOWN 으로 저장됨 */
export const positionLabelOf = (name: string): string =>
  name === "UNKNOWN" ? "미분류" : name;

export interface JobSummaryView {
  id: number;
  brandName: string;
  brandPositionName: string;
  companyDomain?: string;
  companySize?: string;
  positionName?: string;
  positionCategoryName?: string;
  careerType: CareerType;
  careerYears?: string;
  summaryText: string;
  techStackParsed?: string[];
  thumbnailUrl?: string;
  createdAt?: string;
  /** 마감일이 지났거나 마감을 확인한 공고 */
  closed?: boolean;
  closedDate?: string | null;
  isSaved?: boolean;
  memberJobSummaryId?: number;
  memberSaveType?: MemberJobSummarySaveType;
  location?: string | null;
  isRemote?: boolean | null;
  /** 주요 업무와 자격 요건의 앞 두 줄 */
  responsibilityLines?: string[];
  requirementLines?: string[];
  rating?: JobRating | null;
  company?: CompanyBriefView | null;
  /** 내 공고 목록에는 company 대신 번호만 옴 */
  companyProfileId?: number | null;
  interestLevel?: CompanyInterestLevel | null;
  judgement?: JobJudgement | null;
  recommendation?: Recommendation | null;
}

export interface JobSummarySearchResult {
  items: JobSummaryView[];
  size: number;
  hasNext: boolean;
  nextCursor: string | null;
  ranking?: RankingView | null;
}

export type CompanyMetricType =
  | "SALES"
  | "OPERATING_PROFIT"
  | "AVERAGE_SALARY"
  | "ESTIMATED_SALARY"
  | "EMPLOYEES"
  | "HIRED"
  | "LEFT";

export interface CompanyMetricView {
  type: CompanyMetricType;
  value: number;
  source?: string | null;
  baseDate?: string | null;
}

/** 공고를 낸 회사 정보. 모으지 못한 값은 비어 있음 */
export interface CompanyInfoView {
  name: string;
  description?: string | null;
  industry?: string | null;
  foundedYear?: number | null;
  address?: string | null;
  homepage?: string | null;
  ownerName?: string | null;
  corporationType?: string | null;
  tags: string[];
  metrics: CompanyMetricView[];
  collectedAt: string;
  /** 회사 상세 화면의 번호 */
  companyId?: number | null;
  /** 항목마다 한 출처만 고른 대표값 */
  summary?: CompanyMetricView[];
}

export interface JobSummaryDetailView extends JobSummaryView {
  summaryId?: number;
  positionId?: number;
  /** 원문을 다시 읽어 본문이 바뀐 것을 반영한 시각 */
  contentChangedAt?: string | null;
  responsibilities: string;
  requiredQualifications: string;
  preferredQualifications?: string;
  techStack?: string;
  recruitmentProcess?: string;
  benefits?: string;
  additionalInfo?: string;
  sourceUrl?: string;
  memberJobSummaryId?: number;
  memberSaveType?: MemberJobSummarySaveType;
  rating?: JobRating | null;
  insights?: string;
  reviews?: unknown[];
  preparationFocus?: string;
  proofPointsAndMetrics?: string;
  questionsToAsk?: string;
  // AI 분석 필드
  idealCandidate?: string;
  mustHaveSignals?: string;
  transferableStrengthsAndGapPlan?: string;
  storyAngles?: string;
  keyChallenges?: string;
  technicalContext?: string;
  considerations?: string;
}

export interface JobSummaryTextReq {
  brandName: string;
  brandPositionName: string;
  jdText: string;
}

export interface JobSummaryUrlReq {
  brandName: string;
  brandPositionName: string;
  url: string;
}

export type HiringStage =
  | "DOCUMENT"
  | "CODING_TEST"
  | "ASSIGNMENT"
  | "INTERVIEW_1"
  | "INTERVIEW_2"
  | "INTERVIEW_3"
  | "FINAL_INTERVIEW"
  | "COFFEE_CHAT";

export const HIRING_STAGE_LABELS: Record<HiringStage, string> = {
  DOCUMENT: "서류 전형",
  CODING_TEST: "코딩 테스트",
  ASSIGNMENT: "과제 전형",
  INTERVIEW_1: "1차 면접",
  INTERVIEW_2: "2차 면접",
  INTERVIEW_3: "3차 면접",
  FINAL_INTERVIEW: "최종 면접",
  COFFEE_CHAT: "커피챗",
};

export interface ReviewWriteReq {
  hiringStage: HiringStage;
  anonymous: boolean;
  difficultyRating: number;
  satisfactionRating: number;
  prosComment: string;
  consComment: string;
  tip?: string;
}

export type ReviewSortType =
  | "LATEST"
  | "LIKES"
  | "RATING"
  | "DIFFICULTY"
  | "SATISFACTION";

export interface JobSummaryReviewView {
  id: number;
  anonymous: boolean;
  memberId?: number | null;
  memberName?: string | null;
  hiringStage: HiringStage | string;
  difficultyRating: number;
  satisfactionRating: number;
  prosComment: string;
  consComment: string;
  tip?: string | null;
  likeCount: number;
  deleted: boolean;
  createdAt: string;
}

export interface ReviewLikeStat {
  reviewId: number;
  likeCount: number;
  likedByMe: boolean;
}

export interface JobSummaryReviewSearchParams {
  hiringStage?: HiringStage;
  minDifficultyRating?: number;
  maxDifficultyRating?: number;
  minSatisfactionRating?: number;
  maxSatisfactionRating?: number;
  sortBy?: ReviewSortType;
  createdFrom?: string;
  createdTo?: string;
  includeDeleted?: boolean;
}

export interface JobSummaryUrlRes {
  requestId?: string;
  jobSummaryId?: number;
  isDuplicate: boolean;
}

export interface PagedResult<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
}

export interface MemberJobSummaryListItem {
  memberJobSummaryId: number;
  jobSummaryId: number;
  brandName: string;
  positionName: string;
  brandPositionName: string;
  positionCategoryName: string;
  careerType?: CareerType;
  companyDomain?: string;
  companySize?: string;
  saveType: MemberJobSummarySaveType;
  createdAt: string;
  /** 공고를 등록한 시각. createdAt 은 내가 저장한 시각 */
  postedAt?: string | null;
  closed?: boolean;
  closedDate?: string | null;
  companyProfileId?: number | null;
  interestLevel?: CompanyInterestLevel | null;
}

export type HiringStageResult = "PASSED" | "FAILED" | "PENDING";

export const HIRING_STAGE_RESULT_LABELS: Record<HiringStageResult, string> = {
  PASSED: "합격",
  FAILED: "불합격",
  PENDING: "대기중",
};

export interface HiringStageView {
  stage: HiringStage;
  note: string;
  result?: HiringStageResult | null;
  recordedAt: string;
}

export interface CoverLetterView {
  id: number;
  question: string;
  content: string;
  sortOrder: number;
}

/** 처음에 이어서 평가할 공고 */
export interface RatingQueueView {
  target: number;
  rated: number;
  items: JobSummaryView[];
}
