import type { CompanyInterestLevel } from "../types/jobCard";
import type {
  CareerType,
  DeadlineFilter,
  EmployeeRange,
  JobGroup,
  JobRegion,
  JobSummarySearchReq,
  PostingStatus,
  RatingFilter,
  SalesRange,
} from "../types/jobSummary";
import {
  RECOMMEND_CATEGORIES,
  type RecommendLevel,
} from "../types/recommendation.ts";

export const LATEST_SORT = "CREATED_AT_DESC";
export const DEADLINE_SORT = "DEADLINE_ASC";
export const RECOMMENDED_SORT = "RECOMMENDED";
export const RELEVANCE_SORT = "RELEVANCE";
/** 목록은 로그인해야 열려 추천순으로 시작(점수가 없으면 서버가 새 공고부터 줌). 검색어가 있으면 관련도순 */
export const defaultSort = (keyword?: string): string =>
  keyword?.trim() ? RELEVANCE_SORT : RECOMMENDED_SORT;

const splitCsv = (raw: string | null): string[] | undefined => {
  const items = (raw || "")
    .split(",")
    .map((item) => item.trim())
    .filter(Boolean);
  return items.length > 0 ? items : undefined;
};

// 모르는 값을 그대로 보내면 API 가 400 으로 거절
const pick = <T extends string>(
  raw: string | null,
  allowed: readonly T[],
): T | undefined => allowed.find((value) => value === raw);

export const pickAll = <T extends string>(
  raw: string | null,
  allowed: readonly T[],
): T[] | undefined => {
  const chosen = splitCsv(raw) ?? [];
  const items = allowed.filter((value) => chosen.includes(value));
  return items.length > 0 ? items : undefined;
};

export const parseCount = (raw: string | null): number | undefined =>
  raw && /^\d+$/.test(raw) ? Number(raw) : undefined;

export const POSTING_STATUSES: readonly PostingStatus[] = ["OPEN", "CLOSED"];
export const DEADLINES: readonly DeadlineFilter[] = [
  "WITHIN_7_DAYS",
  "OPEN_ENDED",
];
export const JOB_GROUPS: readonly JobGroup[] = ["DEVELOPMENT", "PLANNING"];
export const REGIONS: readonly JobRegion[] = ["SEOUL", "GYEONGGI", "REMOTE"];
export const INTEREST_LEVELS: readonly CompanyInterestLevel[] = [
  "TOP",
  "INTERESTED",
  "WATCHING",
  "EXCLUDED",
];
export const RATING_FILTERS: readonly RatingFilter[] = [
  "UNRATED",
  "HIGH",
  "MIDDLE",
  "LOW",
];
export const EMPLOYEE_RANGES: readonly EmployeeRange[] = [
  "UNDER_50",
  "FROM_50",
  "FROM_300",
  "FROM_1000",
];
export const RECOMMEND_LEVELS: readonly RecommendLevel[] = [
  "STRONG",
  "RECOMMENDED",
];
export const SALES_RANGES: readonly SalesRange[] = [
  "UNDER_10B",
  "FROM_10B",
  "FROM_100B",
];

export const parseSearchParams = (
  params: URLSearchParams,
): JobSummarySearchReq => {
  const text = (key: string) => params.get(key) || undefined;
  const list = (key: string) => splitCsv(params.get(key));
  /** 옛 주소의 값 하나짜리 조건도 목록으로 읽어 고른 조건에 함께 보임 */
  const names = (key: string, single: string) => {
    const values = [
      ...(list(key) ?? []),
      ...(text(single) ? [text(single)!] : []),
    ];
    return values.length > 0 ? [...new Set(values)] : undefined;
  };
  return {
    keyword: text("keyword"),
    careerType: text("careerType") as CareerType | undefined,
    careerTypes: list("careerTypes") as CareerType[] | undefined,
    brandNames: names("brandNames", "brandName"),
    positionCategoryNames: names(
      "positionCategoryNames",
      "positionCategoryName",
    ),
    positionNames: names("positionNames", "positionName"),
    techStacks: list("techStacks"),
    companyDomains: list("companyDomains"),
    companySizes: list("companySizes"),
    createdFrom: text("createdFrom"),
    createdTo: text("createdTo"),
    postingStatus: pick(params.get("postingStatus"), POSTING_STATUSES),
    deadline: pick(params.get("deadline"), DEADLINES),
    years: parseCount(params.get("years")),
    yearsTo: parseCount(params.get("yearsTo")),
    jobGroup: pick(params.get("jobGroup"), JOB_GROUPS),
    regions: pickAll(params.get("regions"), REGIONS),
    matchesMySkills: params.get("matchesMySkills") === "true" || undefined,
    matchesMyYears: params.get("matchesMyYears") === "true" || undefined,
    interestLevels: pickAll(params.get("interestLevels"), INTEREST_LEVELS),
    ratings: pickAll(params.get("ratings"), RATING_FILTERS),
    domains: list("domains"),
    employees: pickAll(params.get("employees"), EMPLOYEE_RANGES),
    sales: pickAll(params.get("sales"), SALES_RANGES),
    minSalary: parseCount(params.get("minSalary")),
    sortBy: text("sortBy") || defaultSort(text("keyword")),
    recommendCategory: pick(
      params.get("recommendCategory"),
      RECOMMEND_CATEGORIES,
    ),
    recommendLevels: pickAll(params.get("recommendLevels"), RECOMMEND_LEVELS),
  };
};

/** 서버가 실제로 쓰는 순서. 줄 세울 수 없는 조건이면 최신순으로 바꿈(JobSummarySearchReq.resolveSort) */
export const usedSort = ({
  keyword,
  sortBy = defaultSort(keyword),
  postingStatus,
  deadline,
}: JobSummarySearchReq): string => {
  const cannotSort =
    (sortBy === RECOMMENDED_SORT && postingStatus === "CLOSED") ||
    (sortBy === DEADLINE_SORT && deadline === "OPEN_ENDED");
  return cannotSort ? LATEST_SORT : sortBy;
};

/** 고른 순서로 줄 세울 수 없는 조건은 함께 지움 */
export const withSort = (
  req: JobSummarySearchReq,
  sortBy: string,
): JobSummarySearchReq => {
  const next = { ...req, sortBy, recommendCategory: undefined };
  return usedSort(next) === sortBy
    ? next
    : { ...next, postingStatus: undefined, deadline: undefined };
};

/** 검색어를 바꿈. 직접 고른 순서는 두고 기본이던 순서만 새 기본으로 옮김 */
export const withKeyword = (
  req: JobSummarySearchReq,
  keyword: string,
): JobSummarySearchReq => {
  const chosen = req.sortBy && req.sortBy !== defaultSort(req.keyword);
  return {
    ...req,
    keyword,
    sortBy: chosen ? req.sortBy : defaultSort(keyword),
  };
};

/** 다른 직군의 직무가 남아 결과가 비지 않게 직무를 비움 */
export const withJobGroup = (
  req: JobSummarySearchReq,
  jobGroup?: JobGroup,
): JobSummarySearchReq => ({ ...req, jobGroup, positionNames: undefined });

/** 하나만 고른 상태에서 다른 값을 누르면 구간, 같은 값은 해제, 구간이 있으면 새로 시작 */
export const withPickedYears = (
  req: JobSummarySearchReq,
  picked: number,
): JobSummarySearchReq => {
  const { years, yearsTo } = req;
  if (years === undefined || yearsTo !== undefined) {
    return { ...req, years: picked, yearsTo: undefined };
  }
  if (picked === years) return { ...req, years: undefined };
  return {
    ...req,
    years: Math.min(years, picked),
    yearsTo: Math.max(years, picked),
  };
};

/** 고른 값이 있으면 빼고 없으면 더함. 하나도 없으면 조건을 지움 */
export const toggled = <T>(chosen: T[] = [], value: T): T[] | undefined => {
  const next = chosen.includes(value)
    ? chosen.filter((item) => item !== value)
    : [...chosen, value];
  return next.length > 0 ? next : undefined;
};

export const toSearchParams = (req: JobSummarySearchReq): URLSearchParams => {
  const params = new URLSearchParams();
  Object.entries(req).forEach(([key, value]) => {
    // 신입은 years 가 0
    if (value === undefined || value === false || value === "") return;
    const text = Array.isArray(value) ? value.join(",") : value.toString();
    if (text) params.set(key, text);
  });
  return params;
};

export const withSearchDefaults = (
  req: JobSummarySearchReq,
): JobSummarySearchReq => ({
  ...req,
  keyword: req.keyword || "",
  brandNames: req.brandNames || (req.brandName ? [req.brandName] : undefined),
  positionCategoryNames:
    req.positionCategoryNames ||
    (req.positionCategoryName ? [req.positionCategoryName] : undefined),
  positionNames:
    req.positionNames || (req.positionName ? [req.positionName] : undefined),
  sortBy: req.sortBy || defaultSort(req.keyword),
});

const cleanList = (values: unknown[]) =>
  values
    .map((item) => (typeof item === "string" ? item.trim() : item))
    .filter((item) => item !== undefined && item !== null && item !== "");

const cleanValue = (value: unknown): unknown => {
  if (typeof value === "string") return value.trim() || undefined;
  if (!Array.isArray(value)) return value ?? undefined;
  const items = cleanList(value);
  return items.length > 0 ? items : undefined;
};

/** 빈 조건을 빼고 글자의 앞뒤 공백을 지운 조건 */
export const cleanSearchReq = (req: JobSummarySearchReq): JobSummarySearchReq =>
  Object.fromEntries(
    Object.entries(req)
      .map(([key, value]) => [key, cleanValue(value)] as const)
      .filter(([, value]) => value !== undefined),
  );

// yyyy-MM-dd 는 문자열 비교가 날짜 순서와 같음
export const isDateRangeInvalid = (req: JobSummarySearchReq): boolean =>
  !!req.createdFrom && !!req.createdTo && req.createdFrom > req.createdTo;
