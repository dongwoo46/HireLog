import type {
  CompanyBriefView,
  JobJudgement,
  JobPreference,
} from "../types/jobCard";
import type { CompanyMetricType, JobSummaryView } from "../types/jobSummary";

const JO = 1_000_000_000_000;
const EOK = 100_000_000;
const MAN = 10_000;
const DAY_MS = 86_400_000;
const CLOSING_SOON_DAYS = 7;

/** 카드용 짧은 금액. 예: 28794424000 → 287억, 52154032 → 5,215만 */
export function shortWon(value: number): string {
  const sign = value < 0 ? "-" : "";
  const amount = Math.abs(value);
  const jo = Math.floor(amount / JO);
  const eok = Math.floor((amount % JO) / EOK);
  if (jo)
    return `${sign}${jo.toLocaleString()}조${eok ? ` ${eok.toLocaleString()}억` : ""}`;
  if (eok) return `${sign}${eok.toLocaleString()}억`;
  return `${sign}${Math.floor(amount / MAN).toLocaleString()}만`;
}

const CAREER_LABELS: Record<string, string> = {
  NEW: "신입",
  EXPERIENCED: "경력",
  BOTH: "신입, 경력",
  ANY: "경력 무관",
};

/** 연차를 모르면 신입과 경력 구분만. 둘 다 모르면 null */
export const careerLabel = ({ careerType, careerYears }: JobSummaryView) =>
  careerYears || CAREER_LABELS[careerType] || null;

export interface Deadline {
  label: string;
  urgent: boolean;
}

/** 날짜만 비교. closedDate 는 yyyy-MM-dd */
export function deadlineOf(
  { closed, closedDate }: Pick<JobSummaryView, "closed" | "closedDate">,
  today = new Date(),
): Deadline {
  if (closed) return { label: "마감", urgent: false };
  if (!closedDate) return { label: "상시채용", urgent: false };
  const [year, month, day] = closedDate.split("-").map(Number);
  const midnight = Date.UTC(
    today.getFullYear(),
    today.getMonth(),
    today.getDate(),
  );
  const left = Math.round((Date.UTC(year, month - 1, day) - midnight) / DAY_MS);
  return {
    label: left === 0 ? "오늘 마감" : `D-${left} 마감`,
    urgent: left <= CLOSING_SOON_DAYS,
  };
}

const FACTS: [CompanyMetricType, string][] = [
  ["EMPLOYEES", "인원"],
  ["SALES", "매출"],
  ["OPERATING_PROFIT", "영업이익"],
  ["AVERAGE_SALARY", "평균 연봉"],
  ["ESTIMATED_SALARY", "추정 연봉"],
];

/** 값이 있는 항목만 정해진 순서로 */
export const companyFacts = ({ metrics }: CompanyBriefView) =>
  FACTS.flatMap(([type, label]) => {
    const metric = metrics.find((item) => item.type === type);
    if (!metric) return [];
    const value =
      type === "EMPLOYEES"
        ? `${metric.value.toLocaleString()}명`
        : shortWon(metric.value);
    return [{ label, value, metric }];
  });

export type Tone = "good" | "bad" | "plain";

export interface JudgementNote {
  text: string;
  tone: Tone;
}

export interface JudgementLine {
  question: string;
  notes: JudgementNote[];
}

const toneOf = (value: number): Tone =>
  value > 0 ? "good" : value < 0 ? "bad" : "plain";

const signed = (value: number, text: string) =>
  `${value > 0 ? "+" : ""}${text}`;

const fitNotes = (
  techCount: number,
  judgement: JobJudgement,
): JudgementNote[] => {
  const matched = judgement.matchedSkills.length;
  const gap = judgement.yearsGap;
  const notes: JudgementNote[] = [];
  if (matched > 0) {
    notes.push({
      text: `기술 ${techCount}개 중 ${matched}개 맞음`,
      tone: "good",
    });
  }
  if (gap === 0) notes.push({ text: "연차 맞음", tone: "good" });
  if (gap != null && gap < 0) {
    notes.push({ text: `연차 ${-gap}년 부족`, tone: "bad" });
  }
  if (gap != null && gap > 0) {
    notes.push({ text: `연차 상한보다 ${gap}년 많음`, tone: "bad" });
  }
  return notes;
};

const wantNotes = ({ wantedDomain }: JobJudgement): JudgementNote[] => {
  if (wantedDomain == null) return [];
  return wantedDomain
    ? [{ text: "원하는 도메인", tone: "good" }]
    : [{ text: "피하고 싶은 도메인", tone: "bad" }];
};

const ratioNote = (label: string, ratio?: number | null): JudgementNote[] =>
  ratio == null || ratio === 1
    ? []
    : [{ text: `${label} ${ratio}배`, tone: ratio > 1 ? "good" : "bad" }];

const growthNote = (label: string, percent?: number | null): JudgementNote[] =>
  percent == null
    ? []
    : [
        {
          text: `${label} ${signed(percent, `${percent}%`)}`,
          tone: toneOf(percent),
        },
      ];

const betterNotes = (
  judgement: JobJudgement,
  company?: CompanyBriefView | null,
): JudgementNote[] => {
  const diff = judgement.salaryDiff;
  const growth = company?.employeeGrowth;
  return [
    ...(diff == null
      ? []
      : [
          {
            text: `평균 연봉 ${signed(diff, shortWon(diff))}`,
            tone: toneOf(diff),
          },
        ]),
    ...ratioNote("인원", judgement.employeesRatio),
    ...ratioNote("매출", judgement.salesRatio),
    ...growthNote("매출 1년 새", company?.salesGrowthPercent),
    ...growthNote(
      `인원 ${growth?.months === 12 ? "1년" : `${growth?.months}달`} 새`,
      growth?.percent,
    ),
  ];
};

/** 연차는 회원 정보라 보지 않음 */
export const isEmptyPreference = (preference: JobPreference) =>
  preference.skills.length === 0 &&
  preference.wantedDomains.length === 0 &&
  preference.avoidedDomains.length === 0 &&
  !preference.currentCompanyProfileId &&
  !preference.baseSalary;

/** 소개글의 첫 문장. API 의 CompanyBriefReader 와 같은 규칙 */
export const firstSentence = (text?: string | null): string | undefined =>
  text
    ?.split(/(?<=[.!?])\s+|\n/)
    .map((sentence) => sentence.trim())
    .find(Boolean);

/** 근거가 있는 질문만. 점수로 합치지 않음 */
export function judgementLines(summary: JobSummaryView): JudgementLine[] {
  const { judgement, company, techStackParsed } = summary;
  if (!judgement) return [];
  return [
    {
      question: "나와 맞나",
      notes: fitNotes(techStackParsed?.length ?? 0, judgement),
    },
    { question: "원하는 회사인가", notes: wantNotes(judgement) },
    { question: "지금보다 나은가", notes: betterNotes(judgement, company) },
  ].filter(({ notes }) => notes.length > 0);
}
