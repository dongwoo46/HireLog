import type {
  CareerType,
  JobSummarySearchReq,
  PostingStatus,
} from "../types/jobSummary";

export type FilterListKey =
  | "brandNames"
  | "positionCategoryNames"
  | "positionNames"
  | "techStacks"
  | "companyDomains"
  | "companySizes";

export type FilterSelection = Record<FilterListKey, string[]>;

const DEFAULT_SORT = "CREATED_AT_DESC";

const normalizeList = (values?: string[]) =>
  (values || [])
    .map((value) => value.trim())
    .filter(Boolean)
    .filter((value, index, array) => array.indexOf(value) === index);

const splitCsv = (raw: string | null): string[] | undefined => {
  const items = (raw || "")
    .split(",")
    .map((item) => item.trim())
    .filter(Boolean);
  return items.length > 0 ? items : undefined;
};

// 모르는 값을 그대로 보내면 API 가 400 으로 거절
const parsePostingStatus = (raw: string | null): PostingStatus | undefined =>
  raw === "OPEN" || raw === "CLOSED" ? raw : undefined;

export const parseSearchParams = (
  params: URLSearchParams,
): JobSummarySearchReq => {
  const text = (key: string) => params.get(key) || undefined;
  const list = (key: string) => splitCsv(params.get(key));
  return {
    keyword: text("keyword"),
    careerType: text("careerType") as CareerType | undefined,
    careerTypes: list("careerTypes") as CareerType[] | undefined,
    brandName: text("brandName"),
    brandNames: list("brandNames"),
    positionCategoryName: text("positionCategoryName"),
    positionCategoryNames: list("positionCategoryNames"),
    positionName: text("positionName"),
    positionNames: list("positionNames"),
    techStacks: list("techStacks"),
    companyDomains: list("companyDomains"),
    companySizes: list("companySizes"),
    createdFrom: text("createdFrom"),
    createdTo: text("createdTo"),
    postingStatus: parsePostingStatus(params.get("postingStatus")),
    sortBy: text("sortBy") || DEFAULT_SORT,
  };
};

export const toSearchParams = (req: JobSummarySearchReq): URLSearchParams => {
  const params = new URLSearchParams();
  Object.entries(req).forEach(([key, value]) => {
    if (!value) return;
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

/** 창에서 고른 값. 예전 주소의 단일 조건(brandName 등)도 목록에 합침 */
export const selectionOf = (req: JobSummarySearchReq): FilterSelection => ({
  brandNames: normalizeList([...(req.brandNames || []), req.brandName || ""]),
  positionCategoryNames: normalizeList([
    ...(req.positionCategoryNames || []),
    req.positionCategoryName || "",
  ]),
  positionNames: normalizeList([
    ...(req.positionNames || []),
    req.positionName || "",
  ]),
  techStacks: normalizeList(req.techStacks),
  companyDomains: normalizeList(req.companyDomains),
  companySizes: normalizeList(req.companySizes),
});

const SINGLE_KEYS: Partial<Record<FilterListKey, keyof JobSummarySearchReq>> = {
  brandNames: "brandName",
  positionCategoryNames: "positionCategoryName",
  positionNames: "positionName",
};

export const toggleFilter = (
  req: JobSummarySearchReq,
  key: FilterListKey,
  value: string,
): JobSummarySearchReq => {
  const target = value.trim();
  if (!target) return req;
  const current = normalizeList(req[key]);
  const next = current.includes(target)
    ? current.filter((item) => item !== target)
    : [...current, target];
  const single = SINGLE_KEYS[key];
  return {
    ...req,
    ...(single ? { [single]: undefined } : {}),
    [key]: next.length > 0 ? next : undefined,
  };
};

export const applySelection = (
  req: JobSummarySearchReq,
): JobSummarySearchReq => {
  const lists = Object.entries(selectionOf(req)).map(([key, values]) => [
    key,
    values.length > 0 ? values : undefined,
  ]);
  return {
    ...req,
    brandName: undefined,
    positionCategoryName: undefined,
    positionName: undefined,
    ...Object.fromEntries(lists),
  };
};

// yyyy-MM-dd 는 문자열 비교가 날짜 순서와 같음
export const isDateRangeInvalid = (req: JobSummarySearchReq): boolean =>
  !!req.createdFrom && !!req.createdTo && req.createdFrom > req.createdTo;
