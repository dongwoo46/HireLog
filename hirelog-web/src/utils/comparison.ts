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

export interface ComparisonDiff {
  text: string;
  /** 배수 아래에 적는 실제 차이 */
  note?: string;
  tone: Tone;
}

export type ComparisonGroup =
  | "보상"
  | "규모와 실적"
  | "성장과 인원"
  | "기본 정보";

export interface ComparisonRow {
  group: ComparisonGroup;
  label: string;
  mine?: ComparisonCell;
  theirs?: ComparisonCell;
  diff?: ComparisonDiff;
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

const valueOf = (
  company: ComparedCompanyView | null | undefined,
  type: CompanyMetricType,
) => company?.metrics.find((item) => item.type === type)?.value;

const salesPerHead = (company?: ComparedCompanyView | null) => {
  const sales = valueOf(company, "SALES");
  const heads = valueOf(company, "EMPLOYEES");
  return sales == null || !heads ? undefined : Math.round(sales / heads);
};

/** 매출과 인원의 기준일이 다를 수 있어 계산값임을 적음 */
const productivity: Side = (company) => {
  const value = salesPerHead(company);
  return value == null
    ? undefined
    : { text: shortWon(value), note: "매출 ÷ 인원" };
};

const leaveRate = (company?: ComparedCompanyView | null) => {
  const heads = valueOf(company, "EMPLOYEES");
  const moved = company?.turnover;
  return moved && heads ? Math.round((moved.left / heads) * 100) : undefined;
};

const leaving: Side = (company) => {
  const rate = leaveRate(company);
  const moved = company.turnover;
  if (rate == null || !moved) return undefined;
  return {
    text: `${rate}%`,
    note: `최근 ${periodOf(moved.months)}, ${moved.left}명`,
  };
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
const wonGap = (
  mine?: number | null,
  theirs?: number | null,
): ComparisonDiff | undefined => {
  if (mine == null || theirs == null) return undefined;
  const gap = theirs - mine;
  if (gap === 0) return { text: "같음", tone: "plain" };
  return { text: signed(gap, shortWon(gap)), tone: toneOf(gap) };
};

const metricGap =
  (type: CompanyMetricType) =>
  ({ mine, theirs }: JobComparisonView) =>
    wonGap(valueOf(mine, type), valueOf(theirs, type));

/** 배수는 API 값, 실제 차이는 양쪽 값에서 뺌 */
const withGap = (
  diff: ComparisonDiff | undefined,
  type: CompanyMetricType,
  format: (gap: number) => string,
  { mine, theirs }: JobComparisonView,
): ComparisonDiff | undefined => {
  const before = valueOf(mine, type);
  const after = valueOf(theirs, type);
  if (!diff || before == null || after == null || before === after) return diff;
  return { ...diff, note: signed(after - before, format(after - before)) };
};

/** 낮을수록 좋음 */
const leaveDiff = ({ mine, theirs }: JobComparisonView) => {
  if (mine?.turnover?.months !== theirs?.turnover?.months) return undefined;
  const diff = percentPointDiff(leaveRate(mine), leaveRate(theirs));
  if (!diff || diff.tone === "plain") return diff;
  return { ...diff, tone: diff.tone === "good" ? "bad" : ("good" as Tone) };
};

const ageDiff = ({ mine, theirs }: JobComparisonView) => {
  const before = mine?.foundedYear;
  const after = theirs?.foundedYear;
  if (!before || !after) return undefined;
  const gap = before - after;
  if (gap === 0) return { text: "같은 해", tone: "plain" as Tone };
  const text = `${Math.abs(gap)}년 ${gap > 0 ? "더 오래" : "짧음"}`;
  return { text, tone: "plain" as Tone };
};

const growthDiff = ({ mine, theirs }: JobComparisonView) => {
  const before = mine?.employeeGrowth;
  const after = theirs?.employeeGrowth;
  if (!before || !after || before.months !== after.months) return undefined;
  return percentPointDiff(before.percent, after.percent);
};

interface RowSpec {
  group: ComparisonGroup;
  label: string;
  side: Side;
  diff?: (view: JobComparisonView) => ComparisonRow["diff"];
}

const PAY_ROWS: RowSpec[] = [
  {
    group: "보상",
    label: "평균 연봉",
    side: metric("AVERAGE_SALARY"),
    diff: (view) => salaryDiff(view.salaryDiff),
  },
  {
    group: "보상",
    label: "추정 연봉",
    side: metric("ESTIMATED_SALARY"),
    diff: metricGap("ESTIMATED_SALARY"),
  },
];

const SCALE_ROWS: RowSpec[] = [
  {
    group: "규모와 실적",
    label: "인원",
    side: metric("EMPLOYEES"),
    diff: (view) =>
      withGap(
        ratioDiff(view.employeesRatio),
        "EMPLOYEES",
        (gap) => `${gap.toLocaleString()}명`,
        view,
      ),
  },
  {
    group: "규모와 실적",
    label: "매출",
    side: metric("SALES"),
    diff: (view) =>
      withGap(ratioDiff(view.salesRatio), "SALES", shortWon, view),
  },
  {
    group: "규모와 실적",
    label: "영업이익",
    side: metric("OPERATING_PROFIT"),
    diff: metricGap("OPERATING_PROFIT"),
  },
  {
    group: "규모와 실적",
    label: "1인당 매출",
    side: productivity,
    diff: ({ mine, theirs }) =>
      wonGap(salesPerHead(mine), salesPerHead(theirs)),
  },
];

const GROWTH_ROWS: RowSpec[] = [
  {
    group: "성장과 인원",
    label: "매출 1년 변화",
    side: salesGrowth,
    diff: ({ mine, theirs }) =>
      percentPointDiff(mine?.salesGrowthPercent, theirs?.salesGrowthPercent),
  },
  {
    group: "성장과 인원",
    label: "인원 변화",
    side: employeeGrowth,
    diff: growthDiff,
  },
  { group: "성장과 인원", label: "입사, 퇴사", side: turnover },
  { group: "성장과 인원", label: "퇴사율", side: leaving, diff: leaveDiff },
];

const BASIC_ROWS: RowSpec[] = [
  { group: "기본 정보", label: "도메인", side: domain },
  {
    group: "기본 정보",
    label: "설립, 벤처 확인",
    side: history,
    diff: ageDiff,
  },
  {
    group: "기본 정보",
    label: "위치",
    side: ({ address }) => textCell(address),
  },
];

const ROWS = [...PAY_ROWS, ...SCALE_ROWS, ...GROWTH_ROWS, ...BASIC_ROWS];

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
    const { group, label } = spec;
    return [{ group, label, mine, theirs, diff }];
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
