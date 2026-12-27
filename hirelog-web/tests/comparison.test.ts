import assert from "node:assert/strict";
import { test } from "node:test";
import type {
  ComparedCompanyView,
  JobComparisonView,
} from "../src/types/comparison.ts";
import { comparisonRows, gainsOf } from "../src/utils/comparison.ts";

const company = (
  extra: Partial<ComparedCompanyView> = {},
): ComparedCompanyView => ({
  id: 1,
  name: "예시회사",
  metrics: [],
  ...extra,
});

const comparison = (
  extra: Partial<JobComparisonView> = {},
): JobComparisonView => ({
  mine: company(),
  theirs: company({ id: 2 }),
  waiting: false,
  newSkills: [],
  sharedSkills: [],
  practices: [],
  scaleSentences: [],
  ...extra,
});

const rowOf = (view: JobComparisonView, label: string) =>
  comparisonRows(view).find((row) => row.label === label);

const salary = (
  type: "AVERAGE_SALARY" | "ESTIMATED_SALARY",
  value: number,
) => ({
  type,
  value,
  source: "NPS",
  baseDate: "2026-11",
});

test("양쪽 값이 모두 없으면 줄을 그리지 않는다", () => {
  assert.deepEqual(comparisonRows(comparison()), []);
});

test("한쪽 값만 있으면 그쪽만 보이고 차이는 비운다", () => {
  const view = comparison({
    theirs: company({ metrics: [{ type: "EMPLOYEES", value: 270 }] }),
  });
  const row = rowOf(view, "인원");
  assert.equal(row?.mine, undefined);
  assert.equal(row?.theirs?.text, "270명");
  assert.equal(row?.diff, undefined);
});

test("적은 연봉이 있으면 지금 회사의 평균 연봉 대신 보인다", () => {
  const view = comparison({
    mine: company({ metrics: [salary("AVERAGE_SALARY", 40_000_000)] }),
    theirs: company({ metrics: [salary("AVERAGE_SALARY", 60_000_000)] }),
    baseSalary: 52_000_000,
    salaryDiff: 8_000_000,
  });
  const row = rowOf(view, "평균 연봉");
  assert.deepEqual(row?.mine, { text: "5,200만", note: "내가 적은 연봉" });
  assert.deepEqual(row?.diff, { text: "+800만", tone: "good" });
});

test("추정 연봉은 평균 연봉과 섞지 않고 차이를 내지 않는다", () => {
  const view = comparison({
    mine: company({ metrics: [salary("ESTIMATED_SALARY", 49_000_000)] }),
    theirs: company({ metrics: [salary("AVERAGE_SALARY", 60_000_000)] }),
  });
  assert.equal(rowOf(view, "평균 연봉")?.mine, undefined);
  assert.equal(rowOf(view, "추정 연봉")?.theirs, undefined);
  assert.equal(rowOf(view, "추정 연봉")?.diff, undefined);
});

test("적자와 0원도 값으로 보인다", () => {
  const view = comparison({
    mine: company({ metrics: [{ type: "OPERATING_PROFIT", value: 0 }] }),
    theirs: company({
      metrics: [{ type: "OPERATING_PROFIT", value: -300_000_000 }],
    }),
  });
  const row = rowOf(view, "영업이익");
  assert.equal(row?.mine?.text, "0만");
  assert.equal(row?.theirs?.text, "-3억");
});

test("성장률 차이는 %p 로 빼서 보인다", () => {
  const view = comparison({
    mine: company({ salesGrowthPercent: 8 }),
    theirs: company({ salesGrowthPercent: -2 }),
  });
  assert.deepEqual(rowOf(view, "매출 1년 변화")?.diff, {
    text: "10%p 낮음",
    tone: "bad",
  });
});

test("인원 변화의 기간이 다르면 기간을 적고 차이를 내지 않는다", () => {
  const view = comparison({
    mine: company({ employeeGrowth: { percent: 7, months: 12 } }),
    theirs: company({ employeeGrowth: { percent: 20, months: 7 } }),
  });
  const row = rowOf(view, "인원 변화");
  assert.deepEqual(row?.mine, { text: "+7%", note: "1년" });
  assert.deepEqual(row?.theirs, { text: "+20%", note: "7달" });
  assert.equal(row?.diff, undefined);
});

test("설립연도와 벤처 확인을 한 칸에 적는다", () => {
  const view = comparison({
    mine: company({ foundedYear: 2019, venture: "CERTIFIED" }),
    theirs: company({ venture: "NOT_LISTED" }),
  });
  const row = rowOf(view, "설립, 벤처 확인");
  assert.equal(row?.mine?.text, "2019년, 확인");
  assert.equal(row?.theirs?.text, "명단에 없음");
});

test("지금 하지 않는 방식만 새 경험이고 하는 방식은 지금 것에 합친다", () => {
  const gains = gainsOf(
    comparison({
      sharedSkills: ["Spring Boot"],
      practices: [
        { practice: "MSA", sentence: "MSA 전환", have: false },
        { practice: "CI_CD", sentence: "배포 자동화", have: true },
      ],
    }),
  );
  assert.deepEqual(
    gains.fresh.map(({ label }) => label),
    ["MSA"],
  );
  assert.deepEqual(gains.current, ["Spring Boot", "배포 자동화"]);
});

const employees = (value: number) => ({ type: "EMPLOYEES" as const, value });
const sales = (value: number) => ({ type: "SALES" as const, value });

test("추정 연봉과 영업이익은 양쪽 값이 있으면 금액 차이를 낸다", () => {
  const profit = (value: number) => ({
    type: "OPERATING_PROFIT" as const,
    value,
  });
  const view = comparison({
    mine: company({
      metrics: [salary("ESTIMATED_SALARY", 49_000_000), profit(300_000_000)],
    }),
    theirs: company({
      metrics: [salary("ESTIMATED_SALARY", 61_000_000), profit(300_000_000)],
    }),
  });
  assert.deepEqual(rowOf(view, "추정 연봉")?.diff, {
    text: "+1,200만",
    tone: "good",
  });
  assert.deepEqual(rowOf(view, "영업이익")?.diff, {
    text: "같음",
    tone: "plain",
  });
});

test("인원과 매출은 배수 아래에 실제 차이를 함께 적는다", () => {
  const view = comparison({
    mine: company({ metrics: [employees(100), sales(5_000_000_000)] }),
    theirs: company({ metrics: [employees(270), sales(3_000_000_000)] }),
    employeesRatio: 2.7,
    salesRatio: 0.6,
  });
  assert.deepEqual(rowOf(view, "인원")?.diff, {
    text: "2.7배",
    note: "+170명",
    tone: "good",
  });
  assert.deepEqual(rowOf(view, "매출")?.diff, {
    text: "0.6배",
    note: "-20억",
    tone: "bad",
  });
});

test("1인당 매출은 매출을 인원으로 나눠 차이를 낸다", () => {
  const view = comparison({
    mine: company({ metrics: [employees(100), sales(10_000_000_000)] }),
    theirs: company({ metrics: [employees(100), sales(30_000_000_000)] }),
  });
  const row = rowOf(view, "1인당 매출");
  assert.equal(row?.mine?.text, "1억");
  assert.deepEqual(row?.diff, { text: "+2억", tone: "good" });
});

test("퇴사율은 낮을수록 좋게 보고 기간이 다르면 차이를 내지 않는다", () => {
  const side = (left: number, months = 12) =>
    company({
      metrics: [employees(100)],
      turnover: { hired: 5, left, months },
    });
  const row = rowOf(comparison({ mine: side(20), theirs: side(10) }), "퇴사율");
  assert.deepEqual(row?.theirs, { text: "10%", note: "최근 1년, 10명" });
  assert.deepEqual(row?.diff, { text: "10%p 낮음", tone: "good" });
  const other = comparison({ mine: side(20), theirs: side(10, 7) });
  assert.equal(rowOf(other, "퇴사율")?.diff, undefined);
});

test("설립 연도가 둘 다 있으면 업력 차이를 적는다", () => {
  const view = comparison({
    mine: company({ foundedYear: 2019 }),
    theirs: company({ foundedYear: 2012 }),
  });
  assert.deepEqual(rowOf(view, "설립, 벤처 확인")?.diff, {
    text: "7년 더 오래",
    tone: "plain",
  });
});
