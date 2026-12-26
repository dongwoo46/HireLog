import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { isAxiosError } from "axios";
import { companyService } from "../services/companyService";

const QUERY_KEY = "company-profiles";

export function useCompanies(query: string, page: number) {
  return useQuery({
    queryKey: [QUERY_KEY, "list", query, page],
    queryFn: () => companyService.getCompanies(query, page),
    placeholderData: keepPreviousData,
    // 같은 요청이 같은 식으로 실패함. 다시 시도는 화면의 버튼으로
    retry: false,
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
