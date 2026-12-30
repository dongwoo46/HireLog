import assert from "node:assert/strict";
import { test } from "node:test";
import type { JobRating } from "../src/types/jobCard.ts";
import { hasSameRating, saveLabel } from "../src/utils/jobRating.ts";

const saved: JobRating = {
  total: 4,
  aspects: { PAY: 3, GROWTH: 5 },
  reasons: {},
  applyIntent: null,
  note: null,
  source: "DIRECT",
};

test("서버가 다듬는 차이는 같은 평점으로 본다", () => {
  const draft: JobRating = {
    ...saved,
    aspects: { GROWTH: 5, PAY: 3 },
    reasons: { PAY: [] },
    applyIntent: undefined,
    note: "  ",
  };

  assert.equal(hasSameRating(draft, saved), true);
});

test("총점, 항목 점수, 메모가 바뀌면 다른 평점이다", () => {
  assert.equal(hasSameRating({ ...saved, total: 5 }, saved), false);
  assert.equal(hasSameRating({ ...saved, aspects: { PAY: 3 } }, saved), false);
  assert.equal(hasSameRating({ ...saved, note: "메모" }, saved), false);
});

test("저장한 평점이 없으면 다른 평점이다", () => {
  assert.equal(hasSameRating(saved, null), false);
});

test("저장한 평점이 있으면 단추는 수정이다", () => {
  assert.equal(saveLabel(false, null), "저장");
  assert.equal(saveLabel(false, saved), "수정");
  assert.equal(saveLabel(true, saved), "저장하는 중");
});
