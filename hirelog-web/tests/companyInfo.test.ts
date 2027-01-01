import assert from "node:assert/strict";
import { test } from "node:test";
import {
  companyHomepageUrl,
  companyPathOf,
  financeKind,
  formatMonth,
  formatWon,
  isGoneRegistration,
  metricLabelWithYear,
  metricOrigin,
  metricValue,
  sourceEmptyMessage,
  ventureNote,
  venturePeriod,
  wantedWaitingMessage,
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

const unfound = {
  name: null,
  formerName: null,
  sources: [{ source: "WANTED", status: "NO_MATCH" }],
} as const;

test("원티드에서 사라져 아무것도 못 모은 등록만 다시 고르라고 알린다", () => {
  const gone = { ...unfound, sources: [...unfound.sources] };

  assert.equal(isGoneRegistration(gone), true);
  // 프로필이 있는 회사는 원티드가 없어도 고른 그대로 둠
  assert.equal(isGoneRegistration({ ...gone, companyProfileId: 3 }), false);
  assert.equal(isGoneRegistration({ ...gone, address: "서울" }), false);
});

test("원티드를 아직 못 모은 회사만 기다리는 안내를 낸다", () => {
  assert.match(wantedWaitingMessage("PENDING") ?? "", /수집 중/);
  assert.match(wantedWaitingMessage("FAILED") ?? "", /다시 시도/);
  assert.equal(wantedWaitingMessage("FETCHED"), null);
  assert.equal(wantedWaitingMessage("NO_MATCH"), null);
  // 웹이 API 보다 먼저 배포되면 값이 없음
  assert.equal(wantedWaitingMessage(undefined), null);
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

test("정부 출처 값이 없는 이유를 출처마다 말로 바꾼다", () => {
  const message = (
    source: "NPS" | "FSC" | "DART" | "VENTURE",
    status: "PENDING" | "FAILED" | "NO_MATCH",
    reason?: string,
  ) => sourceEmptyMessage(source, { status, reason });

  assert.match(message("NPS", "PENDING"), /아직 국민연금/);
  assert.match(message("FSC", "PENDING"), /아직 금융위/);
  assert.match(message("FSC", "FAILED"), /금융위 자료를 읽지 못했어요/);
  assert.match(message("NPS", "NO_MATCH", "NAME_NOT_FOUND"), /사업장이 없어요/);
  assert.match(message("FSC", "NO_MATCH", "NAME_NOT_FOUND"), /법인이 없어요/);
  assert.match(message("NPS", "NO_MATCH", "NO_EVIDENCE"), /주소/);
  assert.match(message("FSC", "NO_MATCH", "NO_EVIDENCE"), /사업자번호/);
  assert.match(message("FSC", "NO_MATCH", "BASIS_NOT_MATCHED"), /국민연금에서/);
  assert.match(message("DART", "NO_MATCH", "NO_REPORT"), /사업보고서가 없어요/);
  assert.match(message("DART", "NO_MATCH", "BASIS_NOT_MATCHED"), /금융위에서/);
  assert.match(message("DART", "PENDING"), /아직 전자공시/);
  assert.match(message("VENTURE", "PENDING"), /아직 벤처기업명단/);
  assert.match(message("VENTURE", "NO_MATCH", "NOT_LISTED"), /명단에 없어요/);
  assert.match(message("VENTURE", "NO_MATCH", "NO_EVIDENCE"), /대표자/);
  assert.match(message("FSC", "NO_MATCH", "모르는 값"), /확인하지 못했어요/);
});

test("벤처 확인을 무엇으로 찾았는지와 대조하지 못한 것을 적는다", () => {
  const venture = {
    evidence: ["DISTRICT", "REPRESENTATIVE"],
    certificates: [],
    listedOn: "2026-05-21",
    collectedAt: "2026-12-27",
  };

  assert.match(ventureNote(venture), /2026-05-21 기준 명단/);
  assert.match(ventureNote(venture), /이름과 지역, 대표자의 성/);
  assert.match(
    ventureNote({ ...venture, evidence: ["DISTRICT"] }),
    /이름과 지역으로 찾았어요. 대표자는 대조하지 못했어요/,
  );
});

test("벤처 확인 기간이 끝났으면 끝났다고 적는다", () => {
  const period = { startsOn: "2023-06-07", endsOn: "2026-06-06" };
  const at = (today: string) => venturePeriod(period, new Date(today));

  assert.equal(at("2026-06-06T23:59:00"), "2023-06-07 ~ 2026-06-06");
  assert.equal(at("2026-06-07T00:00:00"), "2023-06-07 ~ 2026-06-06 (끝남)");
  assert.equal(
    venturePeriod({ startsOn: null, endsOn: null }, new Date()),
    "기간 모름",
  );
});

test("모르는 재무 구분을 별도로 적지 않는다", () => {
  assert.equal(financeKind(true), "연결");
  assert.equal(financeKind(false), "별도");
  assert.equal(financeKind(null), "구분 모름");
});

test("영업이익은 원으로 적고 적자는 음수로 보여준다", () => {
  const metric = {
    type: "OPERATING_PROFIT",
    value: -3485570000,
    source: "FSC",
    baseDate: "2018-12-31",
  } as const;
  assert.equal(metricValue(metric), "-34억 8,557만원");
  assert.equal(metricOrigin(metric), "금융위 · 2018-12-31 기준");
  assert.equal(metricLabelWithYear(metric), "영업이익 2018");
  assert.equal(metricLabelWithYear({ ...metric, baseDate: null }), "영업이익");
  assert.equal(
    metricLabelWithYear({ ...metric, type: "EMPLOYEES" }),
    "사원 수",
  );
});

test("회사 상세 주소는 카드의 회사 번호, 없으면 목록의 회사 번호로 만듦", () => {
  assert.equal(companyPathOf({ company: { id: 7 } }), "/companies/7");
  assert.equal(companyPathOf({ companyProfileId: 9 }), "/companies/9");
  assert.equal(companyPathOf({ company: null, companyProfileId: null }), null);
});
