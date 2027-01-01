import type { CompanyMetricType, CompanyMetricView } from "../types/jobSummary";
import type {
  CompanySourceStatus,
  CompanySourceView,
  CompanyVentureCertificateView,
  CompanyVentureView,
} from "../types/company";
import type { CurrentCompanyView } from "../types/comparison";

const JO = 1_000_000_000_000;
const EOK = 100_000_000;
const MAN = 10_000;

/** 만원 아래는 버림. 예: 28794424000 → 287억 9,442만원 */
export function formatWon(value: number): string {
  const sign = value < 0 ? "-" : "";
  const amount = Math.abs(value);
  const jo = Math.floor(amount / JO);
  const eok = Math.floor((amount % JO) / EOK);
  const man = Math.floor((amount % EOK) / MAN);
  if (!jo && !eok && !man) return `${value.toLocaleString()}원`;
  const parts = [
    jo && `${jo.toLocaleString()}조`,
    eok && `${eok.toLocaleString()}억`,
    man && `${man.toLocaleString()}만`,
  ].filter(Boolean);
  return `${sign}${parts.join(" ")}원`;
}

const HAS_SCHEME = /^[a-z][a-z0-9+.-]*:(?!\d)/i;

/** 회사가 직접 적은 주소. http(s) 가 아닌 주소(javascript: 등)는 링크로 만들지 않음 */
export function companyHomepageUrl(homepage?: string | null): string | null {
  if (!homepage || /\s/.test(homepage)) return null;
  if (/^https?:\/\//i.test(homepage)) return homepage;
  return HAS_SCHEME.test(homepage) ? null : `https://${homepage}`;
}

export const METRIC_LABELS: Record<CompanyMetricType, string> = {
  SALES: "매출액",
  OPERATING_PROFIT: "영업이익",
  AVERAGE_SALARY: "평균 연봉",
  ESTIMATED_SALARY: "추정 연봉",
  EMPLOYEES: "사원 수",
  HIRED: "최근 1년 입사",
  LEFT: "최근 1년 퇴사",
};

/** 매출과 영업이익은 해가 서로 다를 수 있어 연도를 붙임. 예: 영업이익 2018 */
export const metricLabelWithYear = ({ type, baseDate }: CompanyMetricView) =>
  baseDate && (type === "SALES" || type === "OPERATING_PROFIT")
    ? `${METRIC_LABELS[type]} ${baseDate.slice(0, 4)}`
    : METRIC_LABELS[type];

const WON_METRICS: CompanyMetricType[] = [
  "SALES",
  "OPERATING_PROFIT",
  "AVERAGE_SALARY",
  "ESTIMATED_SALARY",
];

const SOURCE_LABELS: Record<string, string> = {
  NPS: "국민연금",
  KODATA: "한국평가데이터",
  FSC: "금융위",
  DART: "전자공시",
  VENTURE: "벤처기업명단",
};

export const metricValue = ({ type, value }: CompanyMetricView) =>
  WON_METRICS.includes(type) ? formatWon(value) : `${value.toLocaleString()}명`;

export const metricOrigin = ({ source, baseDate }: CompanyMetricView) =>
  [source && (SOURCE_LABELS[source] ?? source), baseDate && `${baseDate} 기준`]
    .filter(Boolean)
    .join(" · ");

/** 예: 2026-01 → 2026년 1월 */
export function formatMonth(month: string): string {
  const [year, number] = month.split("-");
  return `${year}년 ${Number(number)}월`;
}

export type GovSource = "NPS" | "FSC" | "DART" | "VENTURE";

const NO_MATCH_MESSAGES: Record<GovSource, Record<string, string>> = {
  NPS: {
    NAME_NOT_FOUND:
      "국민연금 자료에 이름이 같은 사업장이 없어요. 가입자가 3명보다 적은 법인은 자료에 나오지 않아요.",
    NO_EVIDENCE:
      "이름이 같은 사업장은 있지만 주소나 사원 수가 달라 같은 회사인지 확인하지 못했어요.",
    SEVERAL_MATCHED:
      "조건이 맞는 사업장이 여러 곳이라 어느 회사인지 확인하지 못했어요.",
    TOO_MANY_WORKPLACES:
      "이름이 비슷한 사업장이 너무 많아 어느 회사인지 확인하지 못했어요.",
  },
  FSC: {
    NAME_NOT_FOUND: "금융위 자료에 이름이 같은 법인이 없어요.",
    NO_EVIDENCE:
      "이름이 같은 법인은 있지만 사업자번호가 다르거나 없어 같은 회사인지 확인하지 못했어요.",
    SEVERAL_MATCHED:
      "조건이 맞는 법인이 여러 곳이라 어느 회사인지 확인하지 못했어요.",
    TOO_MANY_CORPORATIONS:
      "이름이 비슷한 법인이 너무 많아 어느 회사인지 확인하지 못했어요.",
    BASIS_NOT_MATCHED:
      "국민연금에서 회사를 확인하지 못해 금융위 자료는 찾지 않았어요.",
  },
  DART: {
    NO_REPORT:
      "최근 3년 사업보고서가 없어요. 상장사처럼 공시 의무가 있는 회사만 보고서를 내요.",
    NO_DART_NUMBER: "전자공시에 등록된 번호가 없는 회사예요.",
    NO_EVIDENCE:
      "전자공시에 법인번호가 없거나 금융위와 달라 같은 회사인지 확인하지 못했어요.",
    BASIS_NOT_MATCHED:
      "금융위에서 회사를 확인하지 못해 전자공시는 찾지 않았어요.",
  },
  VENTURE: {
    NOT_LISTED:
      "이름이 같은 회사가 벤처기업명단에 없어요. 명단은 1년에 한 번 갱신돼 최근에 받은 벤처 확인은 빠져 있을 수 있어요.",
    NO_EVIDENCE:
      "이름이 같은 회사는 명단에 있지만 지역이나 대표자가 달라 같은 회사인지 확인하지 못했어요.",
    SEVERAL_MATCHED:
      "같은 지역에 이름이 같은 회사가 여러 곳이라 어느 회사인지 확인하지 못했어요.",
  },
};

/** 정부 출처 칸이 비어 있는 이유 */
export function sourceEmptyMessage(
  source: GovSource,
  { status, reason }: CompanySourceView<unknown>,
): string {
  const label = SOURCE_LABELS[source];
  if (status === "FAILED")
    return `${label} 자료를 읽지 못했어요. 나중에 다시 읽어요.`;
  if (status !== "NO_MATCH") return `아직 ${label} 자료를 읽지 않았어요.`;
  return (
    NO_MATCH_MESSAGES[source][reason ?? ""] ??
    "같은 회사인지 확인하지 못했어요."
  );
}

/** 원티드에서 사라져 아무것도 못 모은 등록. 다른 출처도 찾지 않으므로 다시 골라야 함 */
export const isGoneRegistration = ({
  companyProfileId,
  address,
  sources,
}: Pick<CurrentCompanyView, "companyProfileId" | "address" | "sources">) =>
  !companyProfileId &&
  !address &&
  sources.some((s) => s.source === "WANTED" && s.status === "NO_MATCH") &&
  !sources.some((s) => s.status === "FETCHED");

/** 원티드 값을 아직 못 모은 회사의 안내. 기다릴 것이 없으면 null */
export function wantedWaitingMessage(
  status?: CompanySourceStatus,
): string | null {
  if (status === "PENDING")
    return "원티드 정보를 수집 중이에요. 매시 정각에 모아요.";
  if (status === "FAILED")
    return "원티드를 읽지 못했어요. 나중에 다시 시도해요.";
  return null;
}

/** 벤처 확인을 어느 명단에서 무엇으로 찾았는지 */
export function ventureNote({
  listedOn,
  evidence,
  collectedAt,
}: CompanyVentureView): string {
  const found = evidence.includes("REPRESENTATIVE")
    ? "이름과 지역, 대표자의 성으로 찾았어요."
    : "이름과 지역으로 찾았어요. 대표자는 대조하지 못했어요.";
  return [
    `중소벤처기업부의 ${listedOn ? `${listedOn} 기준 ` : ""}명단에서 ${found}`,
    "명단은 1년에 한 번 갱신돼 그 뒤에 다시 받은 벤처 확인은 나오지 않아요.",
    `${collectedAt}에 마지막으로 찾아봤어요.`,
  ].join(" ");
}

/** 벤처 확인의 유효 기간. 예: 2023-06-07 ~ 2026-06-06 (끝남) */
export function venturePeriod(
  {
    startsOn,
    endsOn,
  }: Pick<CompanyVentureCertificateView, "startsOn" | "endsOn">,
  now: Date,
): string {
  if (!startsOn || !endsOn) return "기간 모름";
  // 종료일 하루는 유효함
  const hasEnded = now >= new Date(`${endsOn}T24:00:00`);
  return `${startsOn} ~ ${endsOn}${hasEnded ? " (끝남)" : ""}`;
}

/** 재무제표의 구분 */
export function financeKind(consolidated?: boolean | null): string {
  if (consolidated == null) return "구분 모름";
  return consolidated ? "연결" : "별도";
}

/** 추정 연봉이 보이는 자리마다 함께 적음 */
export const ESTIMATE_NOTE =
  "추정 연봉은 국민연금 고지금액으로 계산했어요. 월 소득 상한까지만 반영돼 연봉이 높은 회사는 실제보다 낮게 나와요.";

export const hasEstimate = (metrics: CompanyMetricView[]) =>
  metrics.some(({ type }) => type === "ESTIMATED_SALARY");

/** 검색 카드는 company, 내 공고 목록은 companyProfileId로 옴. 모으지 않은 회사는 null */
export function companyPathOf({
  company,
  companyProfileId,
}: {
  company?: { id: number } | null;
  companyProfileId?: number | null;
}): string | null {
  const id = company?.id ?? companyProfileId;
  return id ? `/companies/${id}` : null;
}
