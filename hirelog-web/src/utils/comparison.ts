import { DOMAIN_LABELS } from "../components/jobs/domainLabels.ts";
import type {
  ComparedCompanyView,
  JobComparisonView,
  TechPractice,
  VentureMark,
} from "../types/comparison.ts";
import type { CompanyMetricType } from "../types/jobSummary.ts";
import { shortWon, type Tone } from "./jobCard.ts";

export const TECH_PRACTICE_LABELS: Record<TechPractice, string> = {
  MSA: "MSA",
  LARGE_TRAFFIC: "대용량 트래픽·동시성",
  MESSAGE_QUEUE: "메시지 큐·이벤트",
  CONTAINER_ORCHESTRATION: "쿠버네티스·컨테이너 운영",
  REALTIME: "실시간 처리",
  DISTRIBUTED_STORAGE: "캐시·분산 저장",
  CI_CD: "배포 자동화",
  OBSERVABILITY: "모니터링·장애 대응",
  TEST_AND_REVIEW: "시험·코드 리뷰",
  DATA_PIPELINE: "데이터 파이프라인",
};

const VENTURE_LABELS: Record<VentureMark, string> = {
  CERTIFIED: "확인",
  EXPIRED: "기간 끝남",
  NOT_LISTED: "명단에 없음",
};

const SOURCE_NAMES: Record<string, string> = {
  WANTED: "원티드",
  NPS: "국민연금",
  FSC: "금융위",
  DART: "전자공시",
};

export interface ComparisonCell {
  text: string;
  /** 출처와 기준일, 기간 */
  note?: string;
}

export interface ComparisonRow {
  label: string;
  mine?: ComparisonCell;
  theirs?: ComparisonCell;
  diff?: { text: string; tone: Tone };
}

type Side = (company: ComparedCompanyView) => ComparisonCell | undefined;

const originOf = (source?: string | null, baseDate?: string | null) =>
  [source && (SOURCE_NAMES[source] ?? source), baseDate]
    .filter(Boolean)
    .join(" ") || undefined;

const metric =
  (type: CompanyMetricType): Side =>
  ({ metrics }) => {
    const found = metrics.find((item) => item.type === type);
    if (!found) return undefined;
    const text =
      type === "EMPLOYEES"
        ? `${found.value.toLocaleString()}명`
        : shortWon(found.value);
    return { text, note: originOf(found.source, found.baseDate) };
  };

const signed = (value: number, text: string) =>
  `${value > 0 ? "+" : ""}${text}`;

const toneOf = (value: number): Tone =>
  value > 0 ? "good" : value < 0 ? "bad" : "plain";

const salesGrowth: Side = ({ salesGrowthPercent: percent }) =>
  percent == null ? undefined : { text: signed(percent, `${percent}%`) };

const periodOf = (months: number) => (months === 12 ? "1년" : `${months}달`);

const employeeGrowth: Side = ({ employeeGrowth: growth }) =>
  growth
    ? {
        text: signed(growth.percent, `${growth.percent}%`),
        note: periodOf(growth.months),
      }
    : undefined;

const turnover: Side = ({ turnover: moved }) =>
  moved
    ? {
        text: `${moved.hired}명, ${moved.left}명`,
        note: `최근 ${periodOf(moved.months)}`,
      }
    : undefined;

const textCell = (text?: string | null): ComparisonCell | undefined =>
  text ? { text } : undefined;

const domain: Side = ({ domain: value }) =>
  textCell(value && (DOMAIN_LABELS[value] ?? value));

const history: Side = ({ foundedYear, venture }) =>
  textCell(
    [foundedYear && `${foundedYear}년`, venture && VENTURE_LABELS[venture]]
      .filter(Boolean)
      .join(", "),
  );

const percentPointDiff = (
  mine?: number | null,
  theirs?: number | null,
): ComparisonRow["diff"] => {
  if (mine == null || theirs == null) return undefined;
  const gap = theirs - mine;
  if (gap === 0) return { text: "같음", tone: "plain" };
  return {
    text: `${Math.abs(gap)}%p ${gap > 0 ? "높음" : "낮음"}`,
    tone: toneOf(gap),
  };
};

const ratioDiff = (ratio?: number | null): ComparisonRow["diff"] =>
  ratio == null
    ? undefined
    : {
        text: ratio === 1 ? "같음" : `${ratio}배`,
        tone: toneOf(ratio - 1),
      };

const salaryDiff = (diff?: number | null): ComparisonRow["diff"] =>
  diff == null
    ? undefined
    : { text: signed(diff, shortWon(diff)), tone: toneOf(diff) };

/** 기간이 다른 인원 변화는 견주지 않음 */
const growthDiff = ({ mine, theirs }: JobComparisonView) => {
  const before = mine?.employeeGrowth;
  const after = theirs?.employeeGrowth;
  if (!before || !after || before.months !== after.months) return undefined;
  return percentPointDiff(before.percent, after.percent);
};

interface RowSpec {
  label: string;
  side: Side;
  diff?: (view: JobComparisonView) => ComparisonRow["diff"];
}

const ROWS: RowSpec[] = [
  {
    label: "평균 연봉",
    side: metric("AVERAGE_SALARY"),
    diff: (view) => salaryDiff(view.salaryDiff),
  },
  { label: "추정 연봉", side: metric("ESTIMATED_SALARY") },
  {
    label: "인원",
    side: metric("EMPLOYEES"),
    diff: (view) => ratioDiff(view.employeesRatio),
  },
  {
    label: "매출",
    side: metric("SALES"),
    diff: (view) => ratioDiff(view.salesRatio),
  },
  {
    label: "매출 1년 변화",
    side: salesGrowth,
    diff: ({ mine, theirs }) =>
      percentPointDiff(mine?.salesGrowthPercent, theirs?.salesGrowthPercent),
  },
  { label: "영업이익", side: metric("OPERATING_PROFIT") },
  { label: "인원 변화", side: employeeGrowth, diff: growthDiff },
  { label: "입사, 퇴사", side: turnover },
  { label: "도메인", side: domain },
  { label: "설립, 벤처 확인", side: history },
  { label: "위치", side: ({ address }) => textCell(address) },
];

/** 직접 적은 비교할 연봉이 지금 회사의 평균 연봉보다 먼저 */
const mineCell = (
  { label, side }: RowSpec,
  { mine, baseSalary }: JobComparisonView,
): ComparisonCell | undefined => {
  if (label === "평균 연봉" && baseSalary != null) {
    return { text: shortWon(baseSalary), note: "내가 적은 연봉" };
  }
  return mine ? side(mine) : undefined;
};

/** 양쪽 모두 없는 줄은 뺌 */
export const comparisonRows = (view: JobComparisonView): ComparisonRow[] =>
  ROWS.flatMap((spec) => {
    const mine = mineCell(spec, view);
    const theirs = view.theirs ? spec.side(view.theirs) : undefined;
    if (!mine && !theirs) return [];
    const diff = mine && theirs ? spec.diff?.(view) : undefined;
    return [{ label: spec.label, mine, theirs, diff }];
  });

/** 옮기면 새로 해 볼 것과 지금도 하는 것 */
export const gainsOf = ({
  practices,
  newSkills,
  sharedSkills,
}: JobComparisonView) => {
  const labelled = practices.map((item) => ({
    ...item,
    label: TECH_PRACTICE_LABELS[item.practice],
  }));
  return {
    fresh: labelled.filter(({ have }) => !have),
    newSkills,
    current: [
      ...sharedSkills,
      ...labelled.filter(({ have }) => have).map(({ label }) => label),
    ],
  };
};
