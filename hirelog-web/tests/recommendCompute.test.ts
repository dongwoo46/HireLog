import assert from "node:assert/strict";
import { test } from "node:test";
import type {
  RankingView,
  RecommendCompute,
} from "../src/types/recommendation.ts";
import {
  computeNotice,
  pollInterval,
  unrankedReason,
} from "../src/utils/recommendCompute.ts";

const RANKED = "2026-12-28T00:41:10.5";
const PRESSED = "2026-12-28T01:00:00";
const FINISHED = "2026-12-28T01:02:00";

const ranking: RankingView = {
  computedAt: RANKED,
  rankedUntil: RANKED,
  isOutdated: false,
  ratingCount: 0,
};
const never: RankingView = {
  ...ranking,
  computedAt: null,
  rankedUntil: null,
};
const idle: RecommendCompute = {
  hasProfile: true,
  isDelayed: false,
  isChanged: false,
  rankedUntil: RANKED,
};
const pressed = (
  status: RecommendCompute["status"],
  changed: Partial<RecommendCompute> = {},
): RecommendCompute => ({
  ...idle,
  status,
  requestedAt: PRESSED,
  ...changed,
});

test("커리어 파일이 없는 것과 계산한 적이 없는 것을 다르게 안내한다", () => {
  const noProfile = computeNotice(never, { ...idle, hasProfile: false });
  assert.match(noProfile.text, /커리어 파일이 필요/);
  assert.equal(noProfile.action, "PROFILE");

  const notYet = computeNotice(never, { ...idle, rankedUntil: null });
  assert.match(notYet.text, /아직 추천을 계산하지 않았어요/);
  assert.equal(notYet.action, "COMPUTE");
});

test("기다리거나 계산하는 동안은 누를 수 없고, 읽은 만큼 진행을 보인다", () => {
  const waiting = computeNotice(ranking, pressed("WAITING"));
  assert.match(waiting.text, /계산하고 있어요/);
  assert.equal(waiting.action, "COMPUTING");

  const progress = { done: 400, total: 1000 };
  const running = computeNotice(ranking, pressed("RUNNING", { progress }));
  assert.match(running.text, /공고 1,000건 중 400건/);

  const read = { done: 1000, total: 1000 };
  const scoring = computeNotice(
    ranking,
    pressed("RUNNING", { progress: read }),
  );
  assert.doesNotMatch(scoring.text, /1,000건/);
});

test("계산하는 도중에 먼저 나온 순위도 볼 수 있다", () => {
  const partial = pressed("RUNNING", { rankedUntil: "2026-12-28T01:01:00" });

  const notice = computeNotice(ranking, partial);

  assert.equal(notice.action, "RELOAD");
  assert.match(notice.text, /계산하고 있어요/);
});

test("목록보다 새 순위가 있을 때만 새 순위를 권한다", () => {
  const done = pressed("SUCCEEDED", {
    finishedAt: FINISHED,
    isChanged: true,
    rankedUntil: "2026-12-28T01:01:00",
  });
  assert.equal(computeNotice(ranking, done).action, "RELOAD");

  // 새 순위로 다시 읽은 뒤
  const reloaded = { ...ranking, rankedUntil: done.rankedUntil };
  assert.equal(computeNotice(reloaded, done).action, "COMPUTE");
  assert.match(computeNotice(reloaded, done).text, /확인한 순위/);

  // 상태를 읽은 뒤 매시 계산이 끝나 목록이 더 새것인 때
  assert.equal(computeNotice(reloaded, idle).action, "COMPUTE");
  // 내리는 사이 비중이 바뀐 때
  const outdated = { ...ranking, isOutdated: true };
  assert.equal(computeNotice(outdated, idle).action, "RELOAD");
});

test("바뀐 점수가 없다는 말은 이 화면에서 누른 계산에만 한다", () => {
  const done = pressed("SUCCEEDED", { finishedAt: FINISHED });

  assert.match(computeNotice(ranking, done, PRESSED).text, /바뀐 점수가 없/);
  assert.match(computeNotice(ranking, done).text, /확인한 순위/);
});

test("실패는 그 뒤에 다시 계산되기 전까지만 보인다", () => {
  const failed = pressed("FAILED", { finishedAt: FINISHED });

  const notice = computeNotice(ranking, failed);
  assert.match(notice.text, /계산하지 못했어요. 지금 순위는 마지막 계산/);
  assert.equal(notice.action, "RETRY");
  assert.doesNotMatch(computeNotice(never, failed).text, /마지막 계산/);

  const partly = computeNotice(ranking, { ...failed, isChanged: true });
  assert.match(partly.text, /끝까지 계산하지 못했어요/);
  assert.doesNotMatch(partly.text, /마지막 계산/);

  const later = { ...ranking, computedAt: "2026-12-28T01:41:00" };
  assert.match(computeNotice(later, failed).text, /확인한 순위/);
});

test("오래 처리되지 않으면 계산할 수 없다고 알리고 드물게 확인한다", () => {
  const delayed = pressed("WAITING", { isDelayed: true });

  const notice = computeNotice(ranking, delayed);
  assert.match(notice.text, /지금은 계산할 수 없어요/);
  assert.equal(notice.action, "UNAVAILABLE");
  assert.equal(pollInterval(pressed("WAITING")), 3000);
  assert.equal(pollInterval(delayed), 30000);
  // 매시 계산이 끝난 것도 알려야 함
  assert.equal(pollInterval(pressed("SUCCEEDED")), 300000);
  assert.equal(pollInterval(undefined), 300000);
});

test("상태를 읽지 못해도 순위의 시각은 보이고 누를 수 있다", () => {
  const notice = computeNotice({ ...ranking, ratingCount: 12 }, undefined);

  assert.match(notice.text, /12.28 00:41에 확인한 순위예요. 평점 12건/);
  assert.equal(notice.action, "COMPUTE");
});

test("추천 단계로 거를 순위가 없으면 그 까닭을 알린다", () => {
  const unranked = { ...idle, rankedUntil: null };

  assert.match(unrankedReason(unranked) ?? "", /아직 추천을 계산하지 않았어요/);
  assert.match(
    unrankedReason({ ...unranked, hasProfile: false }) ?? "",
    /커리어 파일이 필요/,
  );
  assert.match(
    unrankedReason({ ...unranked, status: "WAITING" }) ?? "",
    /계산하고 있어요/,
  );
  assert.equal(unrankedReason(idle), null);
  assert.equal(unrankedReason(undefined), null);
});
