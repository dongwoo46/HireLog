import type { JobEvent, JobScreen } from "../types/jobCard";

/** 상세를 연 자리 */
export type OpenedFrom = Pick<
  JobEvent,
  "screen" | "position" | "sortBy" | "filtered"
>;

interface Visit {
  pathname: string;
  search: string;
  hash: string;
  state: unknown;
}

const SCREENS: readonly JobScreen[] = [
  "LIST",
  "RATING",
  "MAIN",
  "MY_JOBS",
  "DETAIL",
];

const PARAMS = ["from", "position", "sortBy", "filtered"];

/** 상세 주소. 새 탭으로 열어도 넘어오게 연 자리를 주소에 실음 */
export const openingPath = (jobSummaryId: number, from: OpenedFrom) => {
  const { screen, position, sortBy, filtered } = from;
  const params = new URLSearchParams({ from: screen });
  if (position !== undefined) params.set("position", String(position));
  if (sortBy) params.set("sortBy", sortBy);
  if (filtered !== undefined) params.set("filtered", String(filtered));
  return `/jd/${jobSummaryId}?${params}`;
};

const openedFromOf = (params: URLSearchParams): OpenedFrom => {
  const screen = SCREENS.find((item) => item === params.get("from"));
  if (!screen) return { screen: "DIRECT" };
  const position = params.get("position");
  const sortBy = params.get("sortBy");
  const filtered = params.get("filtered");
  return {
    screen,
    ...(position && /^\d+$/.test(position) && { position: Number(position) }),
    ...(sortBy && { sortBy }),
    ...(filtered && { filtered: filtered === "true" }),
  };
};

/**
 * 상세를 연 기록과, 기록한 뒤 바꿔 둘 주소와 방문 상태
 *
 * @returns 새로고침이나 뒤로 가기처럼 이미 기록한 방문이면 null
 */
export const openingOf = (
  jobSummaryId: number,
  { pathname, search, hash, state }: Visit,
) => {
  const kept = state as Record<string, unknown> | null;
  if (kept?.openedRecorded) return null;
  const params = new URLSearchParams(search);
  const event: JobEvent = {
    jobSummaryId,
    kind: "OPENED",
    ...openedFromOf(params),
  };
  PARAMS.forEach((name) => params.delete(name));
  const rest = params.toString();
  return {
    event,
    path: `${pathname}${rest && `?${rest}`}${hash}`,
    state: { ...kept, openedRecorded: true } as Record<string, unknown>,
  };
};
