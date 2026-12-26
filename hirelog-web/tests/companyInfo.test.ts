import assert from "node:assert/strict";
import { test } from "node:test";
import { companyHomepageUrl, formatWon } from "../src/utils/companyInfo.ts";

test("원 단위 금액을 억과 만으로 읽기 쉽게 바꾼다", () => {
  assert.equal(formatWon(28794424000), "287억 9,442만원");
  assert.equal(formatWon(52154032), "5,215만원");
  assert.equal(formatWon(300000000), "3억원");
  assert.equal(formatWon(-150000000), "-1억 5,000만원");
  assert.equal(formatWon(0), "0원");
});

test("홈페이지는 http(s) 주소만 링크로 만든다", () => {
  assert.equal(
    companyHomepageUrl("www.example.com"),
    "https://www.example.com",
  );
  assert.equal(companyHomepageUrl("http://example.com"), "http://example.com");
  assert.equal(
    companyHomepageUrl("example.com:8080/a"),
    "https://example.com:8080/a",
  );
  assert.equal(companyHomepageUrl("javascript:alert(1)"), null);
  assert.equal(companyHomepageUrl("data:text/html,x"), null);
  assert.equal(companyHomepageUrl("회사 홈 없음"), null);
  assert.equal(companyHomepageUrl(null), null);
});
