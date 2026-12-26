import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { isAxiosError } from "axios";
import { companyService } from "../services/companyService";

const QUERY_KEY = "company-profiles";

export function useCompanies(query: string, page: number) {
  return useQuery({
    queryKey: [QUERY_KEY, "list", query, page],
    queryFn: () => companyService.getCompanies(query, page),
    placeholderData: keepPreviousData,
    retry: retryOnce,
  });
}

export function useCompany(id: number) {
  const { data, error, refetch } = useQuery({
    queryKey: [QUERY_KEY, "detail", id],
    queryFn: () => companyService.getCompany(id),
    enabled: Number.isInteger(id),
    retry: retryOnce,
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

/** 없는 회사는 다시 불러도 같음 */
const retryOnce = (count: number, error: unknown) =>
  !isNotFound(error) && count < 1;
