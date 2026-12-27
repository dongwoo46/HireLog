import assert from "node:assert/strict";
import { test } from "node:test";
import type { JobJudgement } from "../src/types/jobCard.ts";
import type { JobSummaryView } from "../src/types/jobSummary.ts";
import {
  careerLabel,
  companyFacts,
  deadlineOf,
  firstSentence,
  isEmptyPreference,
  judgementLines,
  shortWon,
} from "../src/utils/jobCard.ts";

const posting = (extra: Partial<JobSummaryView>): JobSummaryView => ({
  id: 1,
  brandName: "예시회사",
  brandPositionName: "백엔드",
  careerType: "BOTH",
  summaryText: "",
  ...extra,
});

const judged = (
  judgement: Partial<JobJudgement>,
  extra: Partial<JobSummaryView> = {},
) =>
  judgementLines(
    posting({ judgement: { matchedSkills: [], ...judgement }, ...extra }),
  ).flatMap(({ notes }) => notes.map(({ text, tone }) => `${text}/${tone}`));

test("금액을 가장 큰 단위로 줄인다", () => {
  assert.equal(shortWon(1_234_567_800_000), "1조 2,345억");
  assert.equal(shortWon(2_000_000_000_000), "2조");
  assert.equal(shortWon(28_794_424_000), "287억");
  assert.equal(shortWon(52_154_032), "5,215만");
  assert.equal(shortWon(-3_485_570_000), "-34억");
});

test("연차가 없으면 신입과 경력 구분을, 둘 다 모르면 아무것도 적지 않는다", () => {
  assert.equal(careerLabel(posting({ careerYears: "3~7년" })), "3~7년");
  assert.equal(careerLabel(posting({})), "신입, 경력");
  assert.equal(careerLabel(posting({ careerType: "UNKNOWN" })), null);
});

test("마감일은 시각과 상관없이 날짜로 센다", () => {
  const late = new Date(2026, 11, 27, 23, 59);
  assert.deepEqual(deadlineOf({ closedDate: "2026-12-27" }, late), {
    label: "오늘 마감",
    urgent: true,
  });
  assert.equal(
    deadlineOf({ closedDate: "2027-01-03" }, late).label,
    "D-7 마감",
  );
  assert.equal(deadlineOf({ closedDate: "2027-01-04" }, late).urgent, false);
  assert.equal(deadlineOf({ closedDate: null }, late).label, "상시채용");
  assert.equal(
    deadlineOf({ closed: true, closedDate: "2026-12-01" }, late).label,
    "마감",
  );
});

test("회사 수치는 있는 것만 정해진 순서로 보인다", () => {
  const facts = companyFacts({
    id: 1,
    name: "예시회사",
    metrics: [
      { type: "ESTIMATED_SALARY", value: 48_650_000 },
      { type: "EMPLOYEES", value: 1234 },
    ],
  });
  assert.deepEqual(
    facts.map(({ label, value }) => `${label} ${value}`),
    ["인원 1,234명", "추정 연봉 4,865만"],
  );
});

test("견준 근거를 좋고 나쁨과 함께 적는다", () => {
  assert.deepEqual(
    judged(
      { matchedSkills: ["Kotlin"], yearsGap: -2, wantedDomain: false },
      { techStackParsed: ["Kotlin", "AWS"] },
    ),
    [
      "기술 2개 중 1개 맞음/good",
      "연차 2년 부족/bad",
      "피하고 싶은 도메인/bad",
    ],
  );
  assert.deepEqual(
    judged(
      { salaryDiff: 8_000_000, employeesRatio: 5.9, salesRatio: 0.5 },
      {
        company: {
          id: 1,
          name: "예시회사",
          metrics: [],
          salesGrowthPercent: -10,
          employeeGrowth: { percent: 20, months: 11 },
        },
      },
    ),
    [
      "평균 연봉 +800만/good",
      "인원 5.9배/good",
      "매출 0.5배/bad",
      "매출 1년 새 -10%/bad",
      "인원 11달 새 +20%/good",
    ],
  );
});

test("견줄 값이 없으면 줄을 만들지 않는다", () => {
  assert.deepEqual(judgementLines(posting({})), []);
  assert.deepEqual(judged({}), []);
});

test("소개는 첫 문장만 옮긴다", () => {
  assert.equal(
    firstSentence("\n 물류를 만들어요. 34억원 투자."),
    "물류를 만들어요.",
  );
  assert.equal(firstSentence(" \n"), undefined);
  assert.equal(firstSentence(null), undefined);
});

test("내 기준을 하나라도 적었으면 비지 않은 것으로 본다", () => {
  const empty = { skills: [], wantedDomains: [], avoidedDomains: [] };
  assert.equal(isEmptyPreference(empty), true);
  assert.equal(isEmptyPreference({ ...empty, skills: ["Kotlin"] }), false);
  assert.equal(isEmptyPreference({ ...empty, baseSalary: 50_000_000 }), false);
  assert.equal(
    isEmptyPreference({ ...empty, currentCompanyProfileId: 3 }),
    false,
  );
});
