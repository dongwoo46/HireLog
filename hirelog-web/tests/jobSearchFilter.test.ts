import assert from "node:assert/strict";
import { test } from "node:test";
import {
  appliedFilters,
  clearFilters,
} from "../src/components/jobs/filterLabels.ts";
import { inJobGroup } from "../src/components/jobs/filterOptions.ts";
import {
  parseSearchParams,
  toggled,
  toSearchParams,
  usedSort,
  withJobGroup,
  withKeyword,
  withPickedYears,
  withSort,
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

test("새 조건을 주소에 담고 그대로 다시 읽는다", () => {
  const req = {
    years: 0,
    deadline: "OPEN_ENDED",
    regions: ["SEOUL", "REMOTE"],
    matchesMySkills: true,
    jobGroup: "PLANNING",
    interestLevels: ["TOP", "EXCLUDED"],
    ratings: ["UNRATED", "HIGH"],
    domains: ["FINTECH"],
    employees: ["FROM_50"],
    sales: ["FROM_10B"],
    minSalary: 50_000_000,
    recommendLevels: ["STRONG"],
  } as const;
  const parsed = parseSearchParams(
    toSearchParams(req as unknown as Parameters<typeof toSearchParams>[0]),
  );

  for (const [key, value] of Object.entries(req)) {
    assert.deepEqual(parsed[key as keyof typeof parsed], value, key);
  }
});

test("모르는 값과 숫자가 아닌 값은 버린다", () => {
  const parsed = parseSearchParams(
    new URLSearchParams(
      "regions=SEOUL,BUSAN&ratings=BEST&years=-1&minSalary=x",
    ),
  );

  assert.deepEqual(parsed.regions, ["SEOUL"]);
  assert.equal(parsed.ratings, undefined);
  assert.equal(parsed.years, undefined);
  assert.equal(parsed.minSalary, undefined);
});

test("연차 구간을 주소에 담고 한 조건으로 보여 준다", () => {
  const req = parseSearchParams(toSearchParams({ years: 1, yearsTo: 3 }));
  const applied = appliedFilters(req).filter((item) => item.key === "years");

  assert.equal(req.yearsTo, 3);
  assert.deepEqual(
    applied.map((item) => item.label),
    ["연차 1년~3년"],
  );
  assert.equal(applied[0].next.years, undefined);
  assert.equal(applied[0].next.yearsTo, undefined);
});

test("연차 구간의 한쪽만 고르면 그 방향만 보여 준다", () => {
  const label = (query: string) =>
    appliedFilters(parseSearchParams(new URLSearchParams(query))).find(
      (item) => item.key === "years",
    )?.label;

  assert.equal(label("years=3"), "연차 3년");
  assert.equal(label("years=0&yearsTo=2"), "연차 신입~2년");
  assert.equal(label("yearsTo=4"), "연차 신입~4년");
});

test("연차를 하나 고른 뒤 다른 하나를 누르면 그 사이가 구간이다", () => {
  const picked = (req: object, years: number) => {
    const next = withPickedYears(req, years);
    return [next.years, next.yearsTo];
  };

  assert.deepEqual(picked({}, 3), [3, undefined]);
  assert.deepEqual(picked({ years: 3 }, 1), [1, 3]);
  assert.deepEqual(picked({ years: 3 }, 5), [3, 5]);
  assert.deepEqual(picked({ years: 3 }, 3), [undefined, undefined]);
  assert.deepEqual(picked({ years: 1, yearsTo: 3 }, 5), [5, undefined]);
  assert.deepEqual(picked({ yearsTo: 3 }, 2), [2, undefined]);
});

test("직무 목록은 고른 직군만, 고르지 않으면 개발과 기획만 보인다", () => {
  const manager = { category: { name: "Product / Planning" } };
  const sales = { category: { name: "Sales" } };

  assert.equal(inJobGroup(manager, "PLANNING"), true);
  assert.equal(inJobGroup(manager, "DEVELOPMENT"), false);
  assert.equal(inJobGroup(manager), true);
  assert.equal(inJobGroup(sales), false);
  assert.equal(inJobGroup({}), false);
});

test("걸린 조건을 하나씩 지우고, 지운 조건만 사라진다", () => {
  const req = parseSearchParams(
    new URLSearchParams(
      "keyword=결제&postingStatus=OPEN&deadline=WITHIN_7_DAYS&years=0&techStacks=Kotlin,Java&companySizes=SEED",
    ),
  );
  const applied = appliedFilters(req);

  assert.deepEqual(
    applied.map(({ label }) => label),
    ["7일 안 마감", "연차 신입", "Kotlin", "Java", "시드 스타트업"],
  );
  assert.equal(applied[0].next.postingStatus, undefined);
  assert.equal(applied[0].next.years, 0);
  assert.deepEqual(applied[2].next.techStacks, ["Java"]);
  assert.deepEqual(appliedFilters(clearFilters(req)), []);
  assert.equal(clearFilters(req).keyword, "결제");
});

test("옛 주소의 값 하나짜리 조건도 고른 조건에 보이고 지울 수 있다", () => {
  const req = parseSearchParams(
    new URLSearchParams(
      "positionName=Backend&positionNames=Backend,Data&brandName=A&careerTypes=NEW&matchesMyYears=true",
    ),
  );
  assert.deepEqual(req.positionNames, ["Backend", "Data"]);
  assert.deepEqual(req.brandNames, ["A"]);
  const labels = appliedFilters(req).map(({ label }) => label);
  for (const label of ["Backend", "Data", "A", "신입", "내 연차에 맞음"])
    assert.ok(labels.includes(label), `${label} 없음`);
});

test("주소에 순서가 없으면 추천순으로 열고, 있으면 그 순서를 지킨다", () => {
  const sortOf = (query: string) =>
    parseSearchParams(new URLSearchParams(query)).sortBy;

  assert.equal(sortOf(""), "RECOMMENDED");
  assert.equal(sortOf("sortBy=CREATED_AT_DESC"), "CREATED_AT_DESC");
});

test("검색어가 있고 주소에 순서가 없으면 관련도순으로 연다", () => {
  const sortOf = (query: string) =>
    parseSearchParams(new URLSearchParams(query)).sortBy;

  assert.equal(sortOf("keyword=카카오"), "RELEVANCE");
  assert.equal(sortOf("keyword=카카오&sortBy=RECOMMENDED"), "RECOMMENDED");
  assert.equal(usedSort({ keyword: "카카오" }), "RELEVANCE");
});

test("검색어를 넣고 지우면 기본이던 순서만 따라 바뀐다", () => {
  const list = parseSearchParams(new URLSearchParams(""));
  const found = withKeyword(list, "카카오");

  assert.equal(found.sortBy, "RELEVANCE");
  assert.equal(withKeyword(found, "토스").sortBy, "RELEVANCE");
  assert.equal(withKeyword(found, "  ").sortBy, "RECOMMENDED");
  const chosen = { ...list, sortBy: "CREATED_AT_DESC" };
  assert.equal(withKeyword(chosen, "카카오").sortBy, "CREATED_AT_DESC");
});

test("서버가 최신순으로 바꾸는 조건이면 화면도 최신순으로 보이고, 순서를 고르면 그 조건을 지운다", () => {
  const closed = { sortBy: "RECOMMENDED", postingStatus: "CLOSED" } as const;
  const openEnded = {
    sortBy: "DEADLINE_ASC",
    postingStatus: "OPEN",
    deadline: "OPEN_ENDED",
  } as const;
  assert.equal(usedSort(closed), "CREATED_AT_DESC");
  assert.equal(usedSort(openEnded), "CREATED_AT_DESC");
  assert.equal(usedSort({ ...closed, postingStatus: "OPEN" }), "RECOMMENDED");

  assert.equal(withSort(closed, "RECOMMENDED").postingStatus, undefined);
  assert.equal(withSort(openEnded, "DEADLINE_ASC").deadline, undefined);
  assert.equal(withSort(openEnded, "RECOMMENDED").deadline, "OPEN_ENDED");
  assert.equal(
    withSort({ recommendCategory: "PAY" }, "CREATED_AT_DESC").recommendCategory,
    undefined,
  );
});

test("추천 단계와 직군을 바꾸고 고른 조건에서 하나씩 지운다", () => {
  assert.deepEqual(toggled(["STRONG"], "RECOMMENDED"), [
    "STRONG",
    "RECOMMENDED",
  ]);
  assert.equal(toggled(["STRONG"], "STRONG"), undefined);
  assert.deepEqual(withJobGroup({ positionNames: ["PM"] }, "DEVELOPMENT"), {
    positionNames: undefined,
    jobGroup: "DEVELOPMENT",
  });

  const applied = appliedFilters({
    recommendLevels: ["STRONG", "RECOMMENDED"],
  });
  assert.deepEqual(
    applied.map(({ label }) => label),
    ["추천 단계: 강추", "추천 단계: 추천"],
  );
  assert.deepEqual(applied[0].next.recommendLevels, ["RECOMMENDED"]);
});
