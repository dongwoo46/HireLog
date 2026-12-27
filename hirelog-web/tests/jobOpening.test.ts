import assert from "node:assert/strict";
import { test } from "node:test";
import { openingOf, openingPath } from "../src/utils/jobOpening.ts";

const visit = (url: string, state: unknown = null) => {
  const { pathname, search, hash } = new URL(url, "https://example.com");
  return openingOf(9, { pathname, search, hash, state });
};

test("링크로 열면 화면, 순서, 정렬, 조건 여부가 상세까지 넘어온다", () => {
  const from = {
    screen: "LIST",
    position: 0,
    sortBy: "DEADLINE_ASC",
    filtered: false,
  } as const;
  assert.deepEqual(visit(openingPath(9, from))?.event, {
    jobSummaryId: 9,
    kind: "OPENED",
    ...from,
  });
  assert.deepEqual(visit(openingPath(9, { screen: "MY_JOBS" }))?.event, {
    jobSummaryId: 9,
    kind: "OPENED",
    screen: "MY_JOBS",
  });
});

test("기록한 방문은 새로고침하거나 돌아와도 다시 기록하지 않는다", () => {
  for (const url of [openingPath(9, { screen: "LIST" }), "/jd/9"]) {
    const opened = visit(url);
    assert.ok(opened);
    assert.equal(visit(opened.path, opened.state), null);
  }
});

test("기록한 뒤 복사한 주소로 열면 DIRECT 로 기록한다", () => {
  const opened = visit(openingPath(9, { screen: "LIST", position: 3 }));
  assert.equal(opened?.path, "/jd/9");
  assert.deepEqual(visit("/jd/9")?.event, {
    jobSummaryId: 9,
    kind: "OPENED",
    screen: "DIRECT",
  });
});

test("기록한 뒤에도 다른 주소 값과 방문 상태는 남는다", () => {
  const opened = visit("/jd/9?from=LIST&position=1&tab=review#prep", {
    keep: 1,
  });
  assert.equal(opened?.path, "/jd/9?tab=review#prep");
  assert.equal(opened?.state.keep, 1);
});

test("모르는 화면은 DIRECT 로, 숫자가 아닌 순서는 빼고 기록한다", () => {
  assert.deepEqual(visit("/jd/9?from=OTHER&position=3")?.event, {
    jobSummaryId: 9,
    kind: "OPENED",
    screen: "DIRECT",
  });
  for (const position of ["", "-1", "1.5", "abc"]) {
    const event = visit(`/jd/9?from=LIST&position=${position}`)?.event;
    assert.deepEqual(event, {
      jobSummaryId: 9,
      kind: "OPENED",
      screen: "LIST",
    });
  }
});
