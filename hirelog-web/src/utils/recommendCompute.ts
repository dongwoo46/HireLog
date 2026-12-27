import type { RankingView, RecommendCompute } from "../types/recommendation";
import { learningNotice, rankedAtLabel } from "./recommendation.ts";

const POLL_MS = 3_000;
const DELAYED_POLL_MS = 30_000;
// 매시 계산이 끝난 것도 알리려고 드물게 확인
const IDLE_POLL_MS = 300_000;

export type ComputeAction =
  | "PROFILE"
  | "COMPUTE"
  | "RETRY"
  | "COMPUTING"
  | "UNAVAILABLE"
  | "RELOAD";

export interface ComputeNotice {
  text: string;
  action: ComputeAction;
}

export const isComputing = (compute?: RecommendCompute | null): boolean =>
  compute?.status === "WAITING" || compute?.status === "RUNNING";

/** 상태를 다시 읽는 간격(ms) */
export const pollInterval = (compute?: RecommendCompute | null): number => {
  if (!isComputing(compute)) return IDLE_POLL_MS;
  return compute?.isDelayed ? DELAYED_POLL_MS : POLL_MS;
};

/** 서버 시각은 모두 같은 모양(ISO)이라 글자 순서가 시각 순서. 없는 쪽이 앞 */
const isLater = (time?: string | null, base?: string | null): boolean =>
  Boolean(time) && (!base || time! > base);

const computingText = ({ status, progress }: RecommendCompute): string => {
  const text = "추천을 계산하고 있어요. 다른 화면으로 가도 돼요.";
  if (status !== "RUNNING" || !progress || progress.done >= progress.total)
    return text;
  return `${text} 공고 ${progress.total.toLocaleString()}건 중 ${progress.done.toLocaleString()}건까지 읽었어요.`;
};

const NO_PROFILE = "추천을 보려면 커리어 파일이 필요해요.";
const NOT_COMPUTED =
  "아직 추천을 계산하지 않았어요. 계산하면 맞는 공고부터 보여요.";

const rankedText = ({ computedAt, ratingCount }: RankingView): string => {
  if (!computedAt) return NOT_COMPUTED;
  return [rankedAtLabel(computedAt), learningNotice(ratingCount)]
    .filter(Boolean)
    .join(" ");
};

const finishedNotice = (
  ranking: RankingView,
  compute: RecommendCompute,
  pressedAt?: string | null,
): ComputeNotice | null => {
  const { status, finishedAt, isChanged, requestedAt } = compute;
  // 실패한 뒤 매시 계산이 성공했으면 지난 일
  if (status === "FAILED" && isLater(finishedAt, ranking.computedAt)) {
    if (isChanged)
      return {
        text: "추천을 끝까지 계산하지 못했어요. 계산한 만큼은 순위에 반영했어요.",
        action: "RETRY",
      };
    const rest = ranking.computedAt ? " 지금 순위는 마지막 계산이에요." : "";
    return { text: `추천을 계산하지 못했어요.${rest}`, action: "RETRY" };
  }
  if (status === "SUCCEEDED" && !isChanged && requestedAt === pressedAt)
    return { text: "새로 바뀐 점수가 없어요.", action: "COMPUTE" };
  return null;
};

const NEW_RANKING: ComputeNotice = {
  text: "순위가 새로 계산됐어요.",
  action: "RELOAD",
};

const idleNotice = (ranking: RankingView): ComputeNotice =>
  ranking.isOutdated
    ? NEW_RANKING
    : { text: rankedText(ranking), action: "COMPUTE" };

/** 지금은 누를 수 없는 까닭. 누를 수 있으면 null */
const blockedNotice = (compute: RecommendCompute): ComputeNotice | null => {
  if (!compute.hasProfile)
    return {
      text: NO_PROFILE,
      action: "PROFILE",
    };
  if (compute.isDelayed)
    return {
      text: "지금은 계산할 수 없어요. 계산하는 서버가 다시 켜지면 이어서 해요.",
      action: "UNAVAILABLE",
    };
  return isComputing(compute)
    ? { text: computingText(compute), action: "COMPUTING" }
    : null;
};

/**
 * 추천순 목록 위의 안내 한 줄과 누를 것
 *
 * @param compute 아직 읽지 못했으면 undefined
 * @param pressedAt 이 화면에서 누른 요청의 시각
 */
export const computeNotice = (
  ranking: RankingView,
  compute?: RecommendCompute | null,
  pressedAt?: string | null,
): ComputeNotice => {
  if (!compute) return idleNotice(ranking);
  const blocked = blockedNotice(compute);
  if (blocked?.action === "PROFILE") return blocked;
  if (isLater(compute.rankedUntil, ranking.rankedUntil))
    return { ...NEW_RANKING, ...(blocked && { text: blocked.text }) };
  return (
    blocked ??
    finishedNotice(ranking, compute, pressedAt) ??
    idleNotice(ranking)
  );
};

/** 순위가 없어 추천 단계로 거를 수 없는 까닭. 순위가 있거나 상태를 읽지 못했으면 null */
export const unrankedReason = (
  compute?: RecommendCompute | null,
): string | null => {
  if (!compute || compute.rankedUntil) return null;
  return blockedNotice(compute)?.text ?? NOT_COMPUTED;
};
