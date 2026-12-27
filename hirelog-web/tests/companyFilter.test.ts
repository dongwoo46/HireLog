import assert from "node:assert/strict";
import { test } from "node:test";
import {
  isFiltered,
  parseCompanySearch,
  toCompanyParams,
  type CompanySearch,
} from "../src/utils/companyFilter.ts";

const read = (query: string) => parseCompanySearch(new URLSearchParams(query));

test("거르기 조건을 주소에 담고 그대로 다시 읽는다", () => {
  const search: CompanySearch = {
    query: "예시",
    page: 2,
    filter: {
      employees: ["FROM_50", "FROM_300"],
      sales: ["FROM_10B"],
      minSalary: 50_000_000,
      // 업종 이름의 쉼표는 나누지 않음
      industry: "IT, 컨텐츠",
    },
  };

  assert.deepEqual(parseCompanySearch(toCompanyParams(search)), search);
});

test("빈 조건은 주소에 남기지 않는다", () => {
  const params = toCompanyParams({ query: "", page: 0, filter: {} });

  assert.equal(params.toString(), "");
  assert.equal(isFiltered(read("").filter), false);
});

test("모르는 값과 잘못된 쪽 번호는 버린다", () => {
  const { page, filter } = read("page=-3&employees=HUGE&sales=&minSalary=abc");

  assert.equal(page, 0);
  assert.equal(isFiltered(filter), false);
});
