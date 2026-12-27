import { DOMAIN_LABELS } from "../components/jobs/domainLabels.ts";
import type {
  CategoryScore,
  Readiness,
  Recommendation,
  RecommendCategory,
  RecommendLearning,
  RecommendWeights,
} from "../types/recommendation";
import { RECOMMEND_CATEGORIES } from "../types/recommendation.ts";
import { shortWon } from "./jobCard.ts";

export const CATEGORY_LABELS: Record<RecommendCategory, string> = {
  GROWTH: "커리어 성장",
  DIRECTION: "방향성·업무",
  SCALE: "다루는 규모",
  DOMAIN: "서비스·도메인",
  PAY: "연봉",
  FAME: "이름값",
  ROLE: "역할·직급",
  TECH: "기술 스택",
  STABILITY: "안정성",
  COMPANY_GROWTH: "회사 성장세",
  CULTURE: "개발 문화·동료",
  WORK_STYLE: "근무 방식",
};

export const LEVEL_LABELS = { STRONG: "강추", RECOMMENDED: "추천" } as const;

const TOPIC_LABELS: Record<string, string> = {
  OWNERSHIP: "오너십·결정",
  STABILITY: "안정성",
  USER_SERVICE: "사용자 서비스",
  COLLABORATION: "협업",
  SCALE_CONCURRENCY: "대용량·동시성",
  OPERATION: "운영",
  LEADERSHIP: "주도·전파",
  CONSISTENCY: "정합성",
  PERFORMANCE: "성능",
  CODE_QUALITY: "코드 품질",
  IMPROVEMENT: "기존 개선",
  TROUBLESHOOTING: "트러블슈팅",
  LEARNING: "배움",
  CUSTOMER_FOCUS: "고객지향",
  DEPLOYMENT: "배포",
  DATA_ML: "데이터·ML",
  COMMON_PLATFORM: "공통화",
  REALTIME: "실시간",
};

const PRACTICE_LABELS: Record<string, string> = {
  codeReview: "코드 리뷰",
  testing: "시험 코드",
  techBlog: "기술 블로그",
  education: "교육 지원",
};

const VERSUS_LABELS = {
  HIGHER: "지금보다 높은 수준",
  SIMILAR: "지금과 비슷한 수준",
  LOWER: "지금보다 낮은 수준",
} as const;

const MIDDLE = 0.5;
const MAX_RAISED = 2;
const EOK = 100_000_000;
const MAN = 10_000;

const topicsOf = (topics: string[] = []) =>
  topics.map((topic) => TOPIC_LABELS[topic] ?? topic).join(", ");

const peopleLabel = (count: number) => {
  if (count < MAN) return `${count.toLocaleString()}명`;
  return count >= EOK
    ? `${(count / EOK).toLocaleString()}억 명`
    : `${Math.round(count / MAN).toLocaleString()}만 명`;
};

const signed = (percent: number) => `${percent > 0 ? "+" : ""}${percent}%`;

const join = (...facts: (string | false | undefined)[]) =>
  facts.filter(Boolean).join(", ");

type Describe = (item: CategoryScore, isHigh: boolean) => string;

const DESCRIBE: Record<RecommendCategory, Describe> = {
  GROWTH: ({ evidence }, isHigh) =>
    evidence.topics
      ? `${topicsOf(evidence.topics)} 경험을 채울 수 있음`
      : isHigh
        ? "부족한 경험을 채울 수 있음"
        : "새로 채울 경험이 적음",
  DIRECTION: (_, isHigh) =>
    isHigh ? "관심 공고와 하는 일이 비슷함" : "관심 공고와 하는 일이 다름",
  SCALE: ({ evidence }, isHigh) =>
    join(
      evidence.users !== undefined &&
        `이용자 ${peopleLabel(evidence.users)} 규모`,
      evidence.topics && `${topicsOf(evidence.topics)}을 다룸`,
    ) || (isHigh ? "큰 규모를 다루는 편" : "큰 규모를 다루는 일이 적음"),
  DOMAIN: ({ evidence }, isHigh) => {
    const name = DOMAIN_LABELS[evidence.domain ?? ""] ?? "알 수 없음";
    if (evidence.wanted === true) return `원하는 도메인: ${name}`;
    if (evidence.wanted === false) return `피하고 싶은 도메인: ${name}`;
    return `관심 회사에 ${isHigh ? "많은" : "드문"} 도메인: ${name}`;
  },
  PAY: ({ evidence }) =>
    join(
      evidence.actual !== undefined &&
        `회사 평균 ${shortWon(evidence.actual)} 원`,
      evidence.low !== undefined &&
        evidence.high !== undefined &&
        `회사 평균 예상 ${shortWon(evidence.low)}~${shortWon(evidence.high)} 원(규모와 실적으로 계산)`,
      evidence.versusNow && VERSUS_LABELS[evidence.versusNow],
      evidence.yearsAbove !== undefined &&
        `요구 연차가 ${evidence.yearsAbove}년 높음`,
      evidence.bonus && "성과급",
      evidence.stock && "스톡옵션",
    ),
  FAME: ({ evidence }, isHigh) =>
    join(
      evidence.listed && "상장사",
      evidence.employees !== undefined &&
        `직원 ${evidence.employees.toLocaleString()}명`,
      evidence.award && "수상이나 1위 이력",
    ) || (isHigh ? "규모가 큰 회사" : "규모가 작은 회사"),
  ROLE: ({ evidence }, isHigh) =>
    join(
      evidence.senior && "시니어나 리드 자리",
      evidence.topics && `${topicsOf(evidence.topics)} 역할`,
      Boolean(evidence.minYears) && `${evidence.minYears}년 이상 요구`,
    ) || (isHigh ? "맡는 역할이 큼" : "이끄는 역할이 적음"),
  TECH: ({ evidence }) =>
    join(
      `공고 기술 ${evidence.total}개 중 ${evidence.matched}개를 씀`,
      evidence.wantedSkills &&
        `관심 공고에 자주 나온 ${evidence.wantedSkills.join(", ")}`,
    ),
  STABILITY: ({ evidence }) =>
    join(
      evidence.profitable !== undefined &&
        (evidence.profitable ? "흑자" : "적자"),
      evidence.age !== undefined && `업력 ${evidence.age}년`,
      evidence.leaverPercent !== undefined &&
        `최근 1년 퇴사 ${evidence.leaverPercent}%`,
    ),
  COMPANY_GROWTH: ({ evidence }) =>
    join(
      evidence.salesGrowthPercent !== undefined &&
        `매출 ${signed(evidence.salesGrowthPercent)}`,
      evidence.employeeGrowthPercent !== undefined &&
        `인원 ${signed(evidence.employeeGrowthPercent)}`,
      evidence.venture && "벤처 확인",
    ),
  CULTURE: ({ evidence }) =>
    join(
      ...(evidence.practices ?? []).map((name) => PRACTICE_LABELS[name]),
      evidence.topics && `${topicsOf(evidence.topics)}을 강조`,
    ),
  WORK_STYLE: ({ evidence }) =>
    join(evidence.remote && "재택", evidence.flexible && "유연근무"),
};

/** 점수의 근거 한 줄. 모르는 카테고리는 «정보 없음» */
export const describeCategory = (item: CategoryScore): string => {
  if (item.score === null || item.score === undefined) return "정보 없음";
  const { learned = 0, startHigh, rated } = item.evidence;
  if (rated) return "내가 매긴 별점으로 계산";
  // 글은 공고의 사실이라 내 별점이 움직인 만큼은 빼고 고름
  const text = DESCRIBE[item.category](item, startHigh ?? item.score >= MIDDLE);
  if (learned === 0) return text;
  return join(text, `내 별점으로 ${learned > 0 ? "올림" : "내림"}`);
};

/** 예: 2026-12-27T07:40:00 → 12.27 07:40에 확인한 순위예요. */
export const rankedAtLabel = (computedAt: string): string =>
  `${computedAt.slice(5, 10).replace("-", ".")} ${computedAt.slice(11, 16)}에 확인한 순위예요.`;

/** 이만큼 모이면 비중도 배움. 수집기의 taste_model.MIN_WEIGHT_RATINGS 와 같은 값 */
const MIN_WEIGHT_RATINGS = 20;
// 이만큼(100 중) 차이 나야 정한 비중과 다르다고 알림
const MIN_WEIGHT_GAP = 3;
const PERCENT = 100;

/** 평점이 적은 동안 추천순 목록에 보이는 안내. 아니면 null */
export const learningNotice = (ratingCount: number): string | null =>
  ratingCount > 0 && ratingCount < MIN_WEIGHT_RATINGS
    ? `평점 ${ratingCount}건으로 배우는 중이에요.`
    : null;

/** 별점에서 무엇을 배웠는지 한 줄 */
export const learningLabel = (learning?: RecommendLearning | null): string => {
  if (!learning || learning.ratingCount === 0)
    return "공고에 별점을 매기면 실제로 중요하게 본 것을 배워 순위에 더해요.";
  const { ratingCount, isReverted } = learning;
  if (isReverted)
    return `평점 ${ratingCount}건으로 배운 순위가 배우기 전보다 별점을 못 맞혀 처음 점수로 보여요. 하루에 한 번 다시 확인해요.`;
  if (ratingCount < MIN_WEIGHT_RATINGS)
    return `평점 ${ratingCount}건으로 배우는 중이에요. ${MIN_WEIGHT_RATINGS}건부터 비중도 배워요.`;
  return `평점 ${ratingCount}건에서 배운 비중을 정한 비중에 더해 써요.`;
};

const stars = (error: number) => `${error.toFixed(1)}개`;

/** 배운 순위가 얼마나 맞는지. 비교한 적이 없으면 null */
export const accuracyLabel = (
  learning?: RecommendLearning | null,
): string | null => {
  const check = learning?.check;
  if (!check) return null;
  const whole = `다음 별점과 평균 ${stars(check.learned.error)} 차이(배우기 전 ${stars(check.start.error)})`;
  if (!check.even) return `${whole}예요.`;
  return `${whole}, «이어서 평가하기»의 공고만 보면 ${stars(check.even.learned.error)} 차이(배우기 전 ${stars(check.even.start.error)})예요.`;
};

export const totalOf = (weights: RecommendWeights) =>
  RECOMMEND_CATEGORIES.reduce((sum, category) => sum + weights[category], 0);

/** 정한 비중과 뚜렷하게 다른, 실제로 쓰는 비중(%). 비슷하면 null */
export const learnedPercent = (
  category: RecommendCategory,
  chosen: RecommendWeights,
  learning?: RecommendLearning | null,
): number | null => {
  if (!learning) return null;
  const percentOf = (weights: RecommendWeights) =>
    Math.round((weights[category] / totalOf(weights)) * PERCENT);
  const used = percentOf(learning.weights);
  return Math.abs(used - percentOf(chosen)) >= MIN_WEIGHT_GAP ? used : null;
};

/** 카테고리 절반 넘게 모르면 순위를 덜 믿을 만함 */
export const lacksInfo = ({ categories }: Recommendation): boolean =>
  categories.filter(({ score }) => score === null || score === undefined)
    .length >
  categories.length / 2;

export interface RecommendReason {
  category: RecommendCategory;
  label: string;
  text: string;
  isRaised: boolean;
}

/** 종합을 크게 올린 카테고리 둘과 가장 크게 낮춘 카테고리 하나 */
export const mainReasons = ({
  categories,
}: Recommendation): RecommendReason[] => {
  const toReason = (item: CategoryScore): RecommendReason => ({
    category: item.category,
    label: CATEGORY_LABELS[item.category],
    text: describeCategory(item),
    isRaised: item.effect > 0,
  });
  const byEffect = [...categories].sort((a, b) => b.effect - a.effect);
  const raised = byEffect.filter((item) => item.effect > 0);
  const lowered = byEffect.filter((item) => item.effect < 0);
  return [...raised.slice(0, MAX_RAISED), ...lowered.slice(-1)].map(toReason);
};

/** 합격 확률이 아님. 판단할 값이 없으면 null */
export const readinessLabel = ({
  isReady,
  topics,
  shortYears,
}: Readiness): string | null => {
  if (isReady === undefined) return null;
  if (isReady) return "지금 지원할 만함";
  const missing = join(
    topics && `${topicsOf(topics)} 경험`,
    Boolean(shortYears) && `연차 ${shortYears}년`,
  );
  return `준비가 필요함: ${missing}`;
};
