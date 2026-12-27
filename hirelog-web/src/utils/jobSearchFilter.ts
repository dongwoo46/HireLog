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
import { RECOMMEND_CATEGORIES } from "../types/recommendation.ts";

const DEFAULT_SORT = "CREATED_AT_DESC";
export const RECOMMENDED_SORT = "RECOMMENDED";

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
    sortBy: text("sortBy") || DEFAULT_SORT,
    recommendCategory: pick(
      params.get("recommendCategory"),
      RECOMMEND_CATEGORIES,
    ),
  };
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
  sortBy: req.sortBy || DEFAULT_SORT,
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
