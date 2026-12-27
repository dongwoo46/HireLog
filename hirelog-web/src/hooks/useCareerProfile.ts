import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isAxiosError } from "axios";
import { toast } from "react-toastify";
import { careerProfileService } from "../services/careerProfileService";
import { parseProfileFile, uploadFailureMessage } from "../utils/careerProfile";

const QUERY_KEY = ["career-profile"];

const failureOf = (error: unknown): string =>
  isAxiosError<{ message?: string }>(error)
    ? uploadFailureMessage(error.response?.status, error.response?.data.message)
    : uploadFailureMessage(undefined);

/** 추천에 쓰는 커리어 파일의 날짜를 읽고 새 파일을 올림 */
export const useCareerProfile = () => {
  const queryClient = useQueryClient();
  const status = useQuery({
    queryKey: QUERY_KEY,
    queryFn: careerProfileService.getStatus,
  });
  const upload = useMutation({
    mutationFn: careerProfileService.upload,
    onSuccess: () => {
      toast.success("커리어 파일을 올렸어요.");
      return queryClient.invalidateQueries({ queryKey: QUERY_KEY });
    },
    onError: (error) => {
      console.error("Failed to upload career profile", error);
      toast.error(failureOf(error));
    },
  });

  const uploadFile = async (file: File) => {
    const profile = parseProfileFile(await file.text());
    if (profile) upload.mutate(profile);
    else toast.error("커리어 파일이 아니에요. 도구가 만든 파일을 골라 주세요.");
  };

  return {
    status: status.data,
    hasFailed: status.isError,
    isUploading: upload.isPending,
    uploadFile,
  };
};
