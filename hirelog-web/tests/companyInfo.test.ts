import assert from "node:assert/strict";
import { test } from "node:test";
import {
  companyHomepageUrl,
  formatMonth,
  formatWon,
  metricOrigin,
  metricValue,
  pensionEmptyMessage,
} from "../src/utils/companyInfo.ts";

test("원 단위 금액을 억과 만으로 읽기 쉽게 바꾼다", () => {
  assert.equal(formatWon(28794424000), "287억 9,442만원");
  assert.equal(formatWon(52154032), "5,215만원");
  assert.equal(formatWon(300000000), "3억원");
  assert.equal(formatWon(1234567800000), "1조 2,345억 6,780만원");
  assert.equal(formatWon(2000000000000), "2조원");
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

test("금액 항목은 원으로, 인원 항목은 명으로 적는다", () => {
  assert.equal(
    metricValue({ type: "ESTIMATED_SALARY", value: 48653196 }),
    "4,865만원",
  );
  assert.equal(metricValue({ type: "EMPLOYEES", value: 4268 }), "4,268명");
});

test("값 옆에 출처와 기준 시점을 적고 모르는 출처는 그대로 적는다", () => {
  const metric = { type: "EMPLOYEES", value: 1 } as const;
  assert.equal(
    metricOrigin({ ...metric, source: "NPS", baseDate: "2026-11-30" }),
    "국민연금 · 2026-11-30 기준",
  );
  assert.equal(metricOrigin({ ...metric, source: "NEW" }), "NEW");
  assert.equal(metricOrigin(metric), "");
});

test("국민연금 달을 읽기 쉽게 바꾼다", () => {
  assert.equal(formatMonth("2026-01"), "2026년 1월");
});

test("국민연금 값이 없는 이유를 말로 바꾼다", () => {
  assert.match(pensionEmptyMessage("PENDING", null), /아직/);
  assert.match(pensionEmptyMessage("FAILED", null), /읽지 못했어요/);
  assert.match(pensionEmptyMessage("NO_MATCH", "NAME_NOT_FOUND"), /이름/);
  assert.match(pensionEmptyMessage("NO_MATCH", "NO_EVIDENCE"), /주소/);
  assert.match(
    pensionEmptyMessage("NO_MATCH", "모르는 값"),
    /확인하지 못했어요/,
  );
});
