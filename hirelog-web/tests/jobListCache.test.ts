import assert from "node:assert/strict";
import { test } from "node:test";
import { changesJobList } from "../src/utils/jobListCache.ts";

test("저장, 평점, 설정, 공고를 바꾸는 요청은 목록을 낡게 한다", () => {
  for (const [method, url] of [
    ["put", "/member-job-summary/1/rating"],
    ["delete", "/member-job-summary/1/save-level"],
    ["post", "/member-job-summary"],
    ["put", "/member-job-preference"],
    ["put", "/member-career-profile"],
    ["put", "/recommendation/weights"],
    ["patch", "/job-summary/1/deactivate"],
  ]) {
    assert.equal(changesJobList(method, url), true, `${method} ${url}`);
  }
});

test("읽기와 행동 기록, 무관한 쓰기는 그대로 둔다", () => {
  assert.equal(changesJobList("get", "/member-job-summary"), false);
  assert.equal(changesJobList("post", "/member-job-events"), false);
  assert.equal(changesJobList("post", "/auth/refresh"), false);
  assert.equal(changesJobList("post", "/boards"), false);
});
