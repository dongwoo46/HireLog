import assert from "node:assert/strict";
import { test } from "node:test";
import {
  parseSearchParams,
  toSearchParams,
} from "../src/utils/jobSearchFilter.ts";

test("모집 상태를 주소에 담고 다시 읽는다", () => {
  const params = toSearchParams({ keyword: "백엔드", postingStatus: "OPEN" });

  assert.equal(params.get("postingStatus"), "OPEN");
  assert.equal(parseSearchParams(params).postingStatus, "OPEN");
});

test("모집 상태가 없거나 모르는 값이면 전체 공고로 본다", () => {
  const read = (query: string) =>
    parseSearchParams(new URLSearchParams(query)).postingStatus;

  assert.equal(read(""), undefined);
  assert.equal(read("postingStatus=ALL"), undefined);
});
