import assert from "node:assert/strict";
import { test } from "node:test";
import { visibleNavLinks } from "../src/components/header/navLinks.ts";

test("상단 바에는 게시판, 문의사항, 서비스 소개가 없다", () => {
  assert.deepEqual(
    visibleNavLinks(true).map((link) => link.label),
    ["JD 목록", "내 공고", "회사"],
  );
});
