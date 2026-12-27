import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isAxiosError } from "axios";
import { toast } from "react-toastify";
import { jobCardService } from "../services/jobCardService";
import type { CurrentCompanyChoice } from "../types/comparison";

const QUERY_KEY = ["current-company"];

/** 서버가 알려 준 거절 이유(주소 형식 등)가 있으면 그대로 */
const failureMessage = (error: unknown) =>
  (isAxiosError(error) && error.response?.data?.message) ||
  "우리 회사를 저장하지 못했어요. 다시 눌러 주세요.";

/** 지금 회사는 내 기준 저장과 따로 바로 저장 */
export const useCurrentCompany = () => {
  const client = useQueryClient();
  const current = useQuery({
    queryKey: QUERY_KEY,
    queryFn: jobCardService.getCurrentCompany,
    // 모으는 상태가 바뀌므로 화면을 열 때마다 다시 읽음
    refetchOnMount: "always",
  });
  const change = useMutation({
    mutationFn: (choice: CurrentCompanyChoice | null) =>
      choice
        ? jobCardService.changeCurrentCompany(choice)
        : jobCardService.clearCurrentCompany(),
    onSuccess: () => client.invalidateQueries({ queryKey: QUERY_KEY }),
    onError: (error) => {
      console.error("Failed to change current company", error);
      toast.error(failureMessage(error));
    },
  });
  return {
    company: current.data,
    isLoading: current.isPending,
    hasFailed: current.isError,
    isSaving: change.isPending,
    change: change.mutate,
  };
};
