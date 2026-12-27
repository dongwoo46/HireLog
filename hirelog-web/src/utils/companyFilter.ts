import type { CompanyFilter } from "../types/company";
import {
  EMPLOYEE_RANGES,
  parseCount,
  pickAll,
  SALES_RANGES,
} from "./jobSearchFilter.ts";

export interface CompanySearch {
  query: string;
  page: number;
  filter: CompanyFilter;
}

export const isFiltered = (filter: CompanyFilter) =>
  Object.values(filter).some((value) => value !== undefined);

export const parseCompanySearch = (params: URLSearchParams): CompanySearch => ({
  query: params.get("q") ?? "",
  page: parseCount(params.get("page")) ?? 0,
  filter: {
    employees: pickAll(params.get("employees"), EMPLOYEE_RANGES),
    sales: pickAll(params.get("sales"), SALES_RANGES),
    minSalary: parseCount(params.get("minSalary")),
    industry: params.get("industry") || undefined,
  },
});

/** 주소와 API 에 같은 이름, 같은 모양으로 보냄 */
export const toFilterParams = ({
  employees,
  sales,
  minSalary,
  industry,
}: CompanyFilter) => ({
  employees: employees?.join(",") || undefined,
  sales: sales?.join(",") || undefined,
  minSalary,
  industry,
});

export const toCompanyParams = ({ query, page, filter }: CompanySearch) => {
  const values = {
    q: query || undefined,
    ...toFilterParams(filter),
    page: page > 0 ? page : undefined,
  };
  const params = new URLSearchParams();
  Object.entries(values).forEach(([key, value]) => {
    if (value !== undefined) params.set(key, String(value));
  });
  return params;
};
