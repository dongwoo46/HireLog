import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { isAxiosError } from "axios";
import { companyService } from "../services/companyService";
import type { CompanyFilter } from "../types/company";

const QUERY_KEY = "company-profiles";

export function useCompanies(
  query: string,
  filter: CompanyFilter,
  page: number,
) {
  return useQuery({
    queryKey: [QUERY_KEY, "list", query, filter, page],
    queryFn: () => companyService.getCompanies(query, page, filter),
    placeholderData: keepPreviousData,
    // 같은 요청이 같은 식으로 실패함. 다시 시도는 화면의 버튼으로
    retry: false,
  });
}

/** 못 읽으면 업종 선택만 숨김. 다른 거르기와 목록은 그대로 */
export function useCompanyIndustries() {
  return useQuery({
    queryKey: [QUERY_KEY, "industries"],
    queryFn: companyService.getIndustries,
  });
}

export function useCompany(id: number) {
  const { data, error, refetch } = useQuery({
    queryKey: [QUERY_KEY, "detail", id],
    queryFn: () => companyService.getCompany(id),
    enabled: Number.isInteger(id),
    // 같은 요청이 같은 식으로 실패함. 다시 시도는 화면의 버튼으로
    retry: false,
  });
  return {
    company: data,
    isMissing: !Number.isInteger(id) || isNotFound(error),
    hasFailed: error !== null,
    refetch,
  };
}

const isNotFound = (error: unknown) =>
  isAxiosError(error) && error.response?.status === 404;
