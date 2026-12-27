import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "react-toastify";
import { recommendationService } from "../services/recommendationService";

const QUERY_KEY = ["recommend-weights"];

/** 추천 카테고리의 비중을 읽고 저장 */
export const useRecommendWeights = () => {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: QUERY_KEY,
    queryFn: recommendationService.getWeights,
  });
  const mutation = useMutation({
    mutationFn: recommendationService.saveWeights,
    onSuccess: () => {
      toast.success("비중을 저장했어요. 추천순에 바로 반영돼요.");
      // 앞서 연 공고 상세의 점수도 비중에 따라 달라짐. 닫힌 화면의 값은 invalidate 로는 다시 읽지 않음
      queryClient.removeQueries({ queryKey: ["recommendation"] });
      return queryClient.invalidateQueries({ queryKey: QUERY_KEY });
    },
    onError: (error) => {
      console.error("Failed to save recommend weights", error);
      toast.error("비중을 저장하지 못했어요. 다시 눌러 주세요.");
    },
  });
  return {
    saved: query.data,
    hasFailed: query.isError,
    isSaving: mutation.isPending,
    save: mutation.mutate,
  };
};
