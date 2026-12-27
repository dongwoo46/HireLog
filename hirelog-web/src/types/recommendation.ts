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
  level?: "STRONG" | "RECOMMENDED" | null;
  total: number;
  categories: CategoryScore[];
  readiness: Readiness;
}

/** 추천순 목록에만 있음 */
export interface RankingView {
  /** 순위를 마지막으로 확인한 시각. 계산한 적이 없으면 null */
  computedAt?: string | null;
  isOutdated: boolean;
}

export type RecommendWeights = Record<RecommendCategory, number>;
