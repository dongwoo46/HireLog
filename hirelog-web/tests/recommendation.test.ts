import assert from "node:assert/strict";
import { test } from "node:test";
import {
  RECOMMEND_CATEGORIES,
  type CategoryScore,
  type Recommendation,
} from "../src/types/recommendation.ts";
import { clearFilters } from "../src/components/jobs/filterLabels.ts";
import {
  parseSearchParams,
  toSearchParams,
} from "../src/utils/jobSearchFilter.ts";
import {
  describeCategory,
  mainReasons,
  rankedAtLabel,
  readinessLabel,
} from "../src/utils/recommendation.ts";

const score = (
  category: CategoryScore["category"],
  value: number | null,
  evidence: CategoryScore["evidence"] = {},
  effect = 0,
): CategoryScore => ({ category, score: value, effect, evidence });

test("모르는 카테고리는 0점이 아니라 정보 없음으로 보여준다", () => {
  for (const category of RECOMMEND_CATEGORIES) {
    assert.equal(describeCategory(score(category, null)), "정보 없음");
  }
});

test("근거를 사람이 읽는 말로 바꾼다", () => {
  const cases: [CategoryScore, string][] = [
    [
      score("GROWTH", 0.9, { topics: ["CONSISTENCY", "OPERATION"] }),
      "정합성, 운영 경험을 채울 수 있음",
    ],
    [score("GROWTH", 0.1), "새로 채울 경험이 적음"],
    [score("SCALE", 0.9, { users: 3_000_000 }), "이용자 300만 명 규모"],
    [score("SCALE", 1, { users: 120_000_000 }), "이용자 1.2억 명 규모"],
    [score("SCALE", 0.6, { users: 3_000 }), "이용자 3,000명 규모"],
    [
      score("DOMAIN", 1, { domain: "FINTECH", wanted: true }),
      "원하는 도메인: 핀테크",
    ],
    [
      score("DOMAIN", 0, { domain: "GAME", wanted: false }),
      "피하고 싶은 도메인: 게임",
    ],
    [
      score("PAY", 0.8, { actual: 90_000_000, bonus: true }),
      "회사 평균 9,000만 원, 성과급",
    ],
    [
      score("PAY", 0.8, { low: 62_000_000, high: 74_000_000 }),
      "회사 평균 예상 6,200만~7,400만 원(규모와 실적으로 계산)",
    ],
    [
      score("PAY", 0.8, {
        low: 62_000_000,
        high: 74_000_000,
        versusNow: "HIGHER",
        yearsAbove: 2,
      }),
      "회사 평균 예상 6,200만~7,400만 원(규모와 실적으로 계산), 지금보다 높은 수준, 요구 연차가 2년 높음",
    ],
    [
      score("PAY", 0.1, { actual: 40_000_000, versusNow: "LOWER" }),
      "회사 평균 4,000만 원, 지금보다 낮은 수준",
    ],
    [
      score("TECH", 0.5, { matched: 0, total: 4, wantedSkills: ["kafka"] }),
      "공고 기술 4개 중 0개를 씀, 관심 공고에 자주 나온 kafka",
    ],
    [
      score("STABILITY", 0.2, { profitable: false, age: 0, leaverPercent: 30 }),
      "적자, 업력 0년, 최근 1년 퇴사 30%",
    ],
    [
      score("COMPANY_GROWTH", 0.5, {
        salesGrowthPercent: 12,
        employeeGrowthPercent: -5,
      }),
      "매출 +12%, 인원 -5%",
    ],
    [
      score("WORK_STYLE", 1, { remote: true, flexible: true }),
      "재택, 유연근무",
    ],
  ];
  for (const [item, expected] of cases) {
    assert.equal(describeCategory(item), expected);
  }
});

test("종합을 크게 올린 둘과 가장 크게 낮춘 하나만 고른다", () => {
  const recommendation: Recommendation = {
    total: 0.6,
    readiness: {},
    categories: [
      score("GROWTH", 0.6, {}, 0.02),
      score("DIRECTION", 1, {}, 0.09),
      score("SCALE", 0.9, {}, 0.05),
      score("PAY", 0.1, {}, -0.04),
      score("FAME", 0.4, {}, -0.01),
      score("ROLE", null),
    ],
  };

  assert.deepEqual(
    mainReasons(recommendation).map(({ category, isRaised }) => [
      category,
      isRaised,
    ]),
    [
      ["DIRECTION", true],
      ["SCALE", true],
      ["PAY", false],
    ],
  );
  assert.deepEqual(
    mainReasons({ ...recommendation, categories: [score("ROLE", null)] }),
    [],
  );
});

test("지원할 만한지와 모자란 것을 알린다", () => {
  assert.equal(readinessLabel({}), null);
  assert.equal(
    readinessLabel({ isReady: true, shortYears: 1 }),
    "지금 지원할 만함",
  );
  assert.equal(
    readinessLabel({ isReady: false, topics: ["SCALE_CONCURRENCY"] }),
    "준비가 필요함: 대용량·동시성 경험",
  );
  assert.equal(
    readinessLabel({ isReady: false, shortYears: 3 }),
    "준비가 필요함: 연차 3년",
  );
});

test("순위를 확인한 시각을 알린다", () => {
  assert.equal(
    rankedAtLabel("2026-12-27T07:40:12.123456"),
    "12.27 07:40에 확인한 순위예요.",
  );
});

test("추천 기준을 주소에 담고, 모르는 값은 종합으로 본다", () => {
  const params = toSearchParams({
    sortBy: "RECOMMENDED",
    recommendCategory: "PAY",
  });
  assert.equal(parseSearchParams(params).recommendCategory, "PAY");
  params.set("recommendCategory", "MONEY");
  assert.equal(parseSearchParams(params).recommendCategory, undefined);
  assert.equal(
    clearFilters({ sortBy: "RECOMMENDED", recommendCategory: "PAY", years: 3 })
      .recommendCategory,
    "PAY",
  );
});
