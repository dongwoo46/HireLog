import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isAxiosError } from "axios";
import { toast } from "react-toastify";
import { recommendationService } from "../services/recommendationService";
import { pollInterval } from "../utils/recommendCompute";

const QUERY_KEY = ["recommend-compute"];
const FAILURE = "추천 계산을 시작하지 못했어요. 다시 눌러 주세요.";

/** «지금 계산» 을 누르고 끝날 때까지 상태를 읽음. 필터를 바꿔도 누른 기록이 남게 목록 화면이 쥐고 있음 */
export const useRecommendCompute = (enabled: boolean) => {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: QUERY_KEY,
    queryFn: recommendationService.getCompute,
    enabled,
    // 다른 화면에 다녀온 사이 끝났거나 커리어 파일을 올렸을 수 있음
    refetchOnMount: "always",
    refetchInterval: ({ state }) => pollInterval(state.data),
  });
  const mutation = useMutation({
    mutationFn: recommendationService.compute,
    onSuccess: (compute) => queryClient.setQueryData(QUERY_KEY, compute),
    onError: (error) => {
      console.error("Failed to request recommend compute", error);
      const message = isAxiosError<{ message?: string }>(error)
        ? error.response?.data.message
        : undefined;
      toast.error(message ?? FAILURE);
    },
  });
  return {
    compute: query.data,
    /** 이 화면에서 누른 요청의 시각 */
    pressedAt: mutation.data?.requestedAt,
    isRequesting: mutation.isPending,
    request: () => mutation.mutate(),
  };
};

export type RecommendComputeState = ReturnType<typeof useRecommendCompute>;
