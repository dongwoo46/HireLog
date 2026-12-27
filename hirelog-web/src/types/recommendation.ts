/** 순서는 화면에 보이는 순서. 서버의 RecommendCategory 와 같은 이름 */
export const RECOMMEND_CATEGORIES = [
  "GROWTH",
  "DIRECTION",
  "SCALE",
  "DOMAIN",
  "PAY",
  "FAME",
  "ROLE",
  "TECH",
  "STABILITY",
  "COMPANY_GROWTH",
  "CULTURE",
  "WORK_STYLE",
] as const;

export type RecommendCategory = (typeof RECOMMEND_CATEGORIES)[number];

/** 카테고리마다 다른 값이 들어 있음. 모르는 값은 없음 */
export interface CategoryEvidence {
  topics?: string[];
  users?: number;
  domain?: string;
  wanted?: boolean;
  /** 실제 회사 평균 연봉(원) */
  actual?: number;
  /** 예상한 회사 평균 연봉의 범위(원) */
  low?: number;
  high?: number;
  /** 회사 평균이 내 비교 연봉보다 높은지 */
  versusNow?: "HIGHER" | "SIMILAR" | "LOWER";
  /** 요구 연차가 내 연차보다 많은 해 */
  yearsAbove?: number;
  bonus?: boolean;
  stock?: boolean;
  employees?: number;
  listed?: boolean;
  award?: boolean;
  senior?: boolean;
  minYears?: number;
  matched?: number;
  total?: number;
  /** 관심 공고에 자주 나왔지만 내가 쓰지 않는 기술 */
  wantedSkills?: string[];
  profitable?: boolean;
  age?: number;
  leaverPercent?: number;
  salesGrowthPercent?: number;
  employeeGrowthPercent?: number;
  venture?: boolean;
  practices?: string[];
  remote?: boolean;
  flexible?: boolean;
  /** 내 별점으로 올리거나 내린 점수(0~1). 조금 움직였으면 없음 */
  learned?: number;
  /** 내 별점을 더하기 전에 가운데 이상이었는지. learned 와 함께 있음 */
  startHigh?: boolean;
  /** 공고와 회사에는 근거가 없고 내가 매긴 별점만 있음 */
  rated?: boolean;
}

export interface CategoryScore {
  category: RecommendCategory;
  /** 직군 안의 순위(0~1). 모르면 null */
  score?: number | null;
  /** 종합을 올리거나 내린 만큼 */
  effect: number;
  evidence: CategoryEvidence;
}

export interface Readiness {
  isReady?: boolean;
  topics?: string[];
  shortYears?: number;
}

/** 나에게만 보이는 추천 단계와 이유 */
export interface Recommendation {
  level?: RecommendLevel | null;
  total: number;
  categories: CategoryScore[];
  readiness: Readiness;
}

export type RecommendLevel = "STRONG" | "RECOMMENDED";

/** «지금 계산» 의 상태 */
export interface RecommendCompute {
  hasProfile: boolean;
  /** 누른 적이 없으면 없음 */
  status?: "WAITING" | "RUNNING" | "SUCCEEDED" | "FAILED" | null;
  requestedAt?: string | null;
  finishedAt?: string | null;
  /** 오래 기다려도 처리되지 않음 */
  isDelayed: boolean;
  /** 누른 뒤 순위가 바뀌었는지 */
  isChanged: boolean;
  /** 지금 순위의 시각. 목록의 것보다 새것이면 목록이 옛 순위 */
  rankedUntil?: string | null;
  /** 글을 읽은 공고 수. 계산 중일 때만 */
  progress?: { done: number; total: number } | null;
}

/** 추천순 목록에만 있음 */
export interface RankingView {
  /** 순위를 마지막으로 확인한 시각. 계산한 적이 없으면 null */
  computedAt?: string | null;
  /** 이 시각까지의 점수로 줄 세움 */
  rankedUntil?: string | null;
  isOutdated: boolean;
  /** 배우는 데 쓴 내 평점 수 */
  ratingCount: number;
}

export type RecommendWeights = Record<RecommendCategory, number>;

interface Accuracy {
  /** 예상 별점과 매긴 별점의 차이(별 개수) */
  error: number;
}

/** 앞의 별점으로 배워 뒤의 별점을 맞혀 본 결과. start 는 배우기 전 */
interface AccuracyPair {
  learned: Accuracy;
  start: Accuracy;
}

/** 별점에서 배운 취향 */
export interface RecommendLearning {
  ratingCount: number;
  /** 배우기 전보다 못 맞혀 처음 점수로 되돌렸는지 */
  isReverted: boolean;
  /** 배운 것까지 더해 실제로 쓰는 비중 */
  weights: RecommendWeights;
  /** 평점이 모자라면 null */
  check?: (AccuracyPair & { even?: AccuracyPair | null }) | null;
}
