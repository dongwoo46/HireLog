import type { JobSummarySearchReq } from "../../types/jobSummary";
import {
  COMPANY_SIZE_LABELS,
  positionLabelOf,
} from "../../types/jobSummary.ts";
import type { RecommendLevel } from "../../types/recommendation";
import { LEVEL_LABELS } from "../../utils/recommendation.ts";
import { DOMAIN_LABELS } from "./domainLabels.ts";

type Labels = Record<string, string>;

export const INTEREST_LABELS: Labels = {
  TOP: "최고 관심",
  INTERESTED: "관심",
  WATCHING: "지켜보기",
  EXCLUDED: "제외",
};
export const JOB_GROUP_LABELS: Labels = {
  DEVELOPMENT: "개발",
  PLANNING: "기획",
};
export const RATING_LABELS: Labels = {
  UNRATED: "아직 안 매김",
  HIGH: "4점 이상",
  MIDDLE: "3점",
  LOW: "2점 이하",
};
export const REGION_LABELS: Labels = {
  SEOUL: "서울",
  GYEONGGI: "경기",
  REMOTE: "원격 가능",
};
export const EMPLOYEE_LABELS: Labels = {
  UNDER_50: "50명 미만",
  FROM_50: "50~299명",
  FROM_300: "300~999명",
  FROM_1000: "1,000명 이상",
};
export const SALES_LABELS: Labels = {
  UNDER_10B: "100억 미만",
  FROM_10B: "100억~1,000억",
  FROM_100B: "1,000억 이상",
};
const CAREER_LABELS: Labels = {
  NEW: "신입",
  EXPERIENCED: "경력",
  BOTH: "신입, 경력",
};

export const yearsLabel = (years: number) =>
  years === 0 ? "신입" : years >= 6 ? "6년 이상" : `${years}년`;

const yearsRangeLabel = ({ years, yearsTo }: JobSummarySearchReq) => {
  if (yearsTo === undefined) {
    return years === undefined ? undefined : `연차 ${yearsLabel(years)}`;
  }
  const from = years ?? 0;
  const range =
    from === yearsTo
      ? yearsLabel(from)
      : `${yearsLabel(from)}~${yearsLabel(yearsTo)}`;
  return `연차 ${range}`;
};

export const SALARY_OPTIONS = [40_000_000, 50_000_000, 60_000_000, 70_000_000];

export const salaryLabel = (won: number) =>
  `${(won / 10_000_000).toLocaleString()}천만 이상`;

export interface AppliedFilter {
  key: string;
  label: string;
  /** 이 조건만 지운 검색 조건 */
  next: JobSummarySearchReq;
}

const LISTS: [keyof JobSummarySearchReq, (value: string) => string][] = [
  [
    "recommendLevels",
    (value) => `추천 단계: ${LEVEL_LABELS[value as RecommendLevel]}`,
  ],
  ["interestLevels", (value) => `관심 회사: ${INTEREST_LABELS[value]}`],
  ["ratings", (value) => `평점: ${RATING_LABELS[value]}`],
  ["positionNames", positionLabelOf],
  ["regions", (value) => REGION_LABELS[value]],
  ["techStacks", (value) => value],
  ["domains", (value) => DOMAIN_LABELS[value] ?? value],
  ["employees", (value) => EMPLOYEE_LABELS[value]],
  ["sales", (value) => `매출 ${SALES_LABELS[value]}`],
  // 아래는 옛 주소로 들어온 조건
  ["careerTypes", (value) => CAREER_LABELS[value] ?? value],
  ["brandNames", (value) => value],
  ["positionCategoryNames", (value) => value],
  ["companyDomains", (value) => DOMAIN_LABELS[value] ?? value],
  [
    "companySizes",
    (value) =>
      COMPANY_SIZE_LABELS[value as keyof typeof COMPANY_SIZE_LABELS] ?? value,
  ],
];

const statusLabel = ({ postingStatus, deadline }: JobSummarySearchReq) => {
  if (deadline === "WITHIN_7_DAYS") return "7일 안 마감";
  if (deadline === "OPEN_ENDED") return "상시채용";
  if (postingStatus === "OPEN") return "모집 중";
  return postingStatus === "CLOSED" ? "마감" : undefined;
};

const dateLabel = ({ createdFrom, createdTo }: JobSummarySearchReq) =>
  createdFrom || createdTo
    ? `등록일 ${createdFrom ?? ""}~${createdTo ?? ""}`
    : undefined;

/** 검색어와 정렬을 뺀 모든 조건. 화면에서 하나씩 지움 */
export function appliedFilters(req: JobSummarySearchReq): AppliedFilter[] {
  const singles: [string, string | undefined, Partial<JobSummarySearchReq>][] =
    [
      [
        "status",
        statusLabel(req),
        { postingStatus: undefined, deadline: undefined },
      ],
      [
        "jobGroup",
        req.jobGroup && `직군: ${JOB_GROUP_LABELS[req.jobGroup]}`,
        { jobGroup: undefined },
      ],
      [
        "matchesMySkills",
        req.matchesMySkills ? "내 기술과 3개 이상 겹침" : undefined,
        { matchesMySkills: undefined },
      ],
      [
        "matchesMyYears",
        req.matchesMyYears ? "내 연차에 맞음" : undefined,
        { matchesMyYears: undefined },
      ],
      ["years", yearsRangeLabel(req), { years: undefined, yearsTo: undefined }],
      [
        "minSalary",
        req.minSalary === undefined
          ? undefined
          : `연봉 ${salaryLabel(req.minSalary)}`,
        { minSalary: undefined },
      ],
      [
        "created",
        dateLabel(req),
        { createdFrom: undefined, createdTo: undefined },
      ],
      [
        "careerType",
        req.careerType && CAREER_LABELS[req.careerType],
        { careerType: undefined },
      ],
    ];
  const lists = LISTS.flatMap(([key, labelOf]) => {
    const values = (req[key] as string[] | undefined) ?? [];
    return values.map((value) => {
      const rest = values.filter((item) => item !== value);
      return {
        key: `${key}-${value}`,
        label: labelOf(value),
        next: { ...req, [key]: rest.length > 0 ? rest : undefined },
      };
    });
  });
  return [
    ...singles.flatMap(([key, label, cleared]) =>
      label ? [{ key, label, next: { ...req, ...cleared } }] : [],
    ),
    ...lists,
  ];
}

/** 검색어와 정렬만 남김 */
export const clearFilters = ({
  keyword,
  sortBy,
  recommendCategory,
}: JobSummarySearchReq): JobSummarySearchReq => ({
  keyword,
  sortBy,
  recommendCategory,
});
