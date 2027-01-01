import { useMutation, useQueryClient } from "@tanstack/react-query";
import { isAxiosError } from "axios";
import { useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import { companyService } from "../services/companyService";
import type { PensionWorkplace } from "../types/comparison";

interface AddCompany {
  wantedAddress?: string;
  workplace?: PensionWorkplace;
}

/** 서버가 알려 준 거절 이유(주소 형식 등)가 있으면 그대로 */
const failureMessage = (error: unknown) =>
  (isAxiosError(error) && error.response?.data?.message) ||
  "회사를 추가하지 못했어요. 다시 눌러 주세요.";

export const useAddCompany = () => {
  const client = useQueryClient();
  const navigate = useNavigate();
  const mutation = useMutation({
    mutationFn: ({ wantedAddress, workplace }: AddCompany) =>
      companyService.addCompany(wantedAddress, workplace),
    onSuccess: ({ id, visible }) => {
      // 회사 화면들의 조회를 새로 읽음
      client.invalidateQueries({ queryKey: ["company-profiles"] });
      if (visible) navigate(`/companies/${id}`);
      else toast.success("등록했어요. 다음 수집 때 목록에 나타나요.");
    },
    onError: (error) => {
      console.error("Failed to add company", error);
      toast.error(failureMessage(error));
    },
  });
  return { add: mutation.mutate, isAdding: mutation.isPending };
};
