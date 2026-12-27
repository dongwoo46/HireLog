import type {
  Recommendation,
  RecommendCompute,
  RecommendLearning,
  RecommendWeights,
} from "../types/recommendation";
import { apiClient } from "../utils/apiClient";

export interface RecommendWeightsRes {
  weights: RecommendWeights;
  /** 바꾸기 전의 비중 */
  defaults: RecommendWeights;
  /** 별점에서 배운 적이 없으면 null */
  learning?: RecommendLearning | null;
}

const NO_CONTENT = 204;

export const recommendationService = {
  /** 아직 계산하지 않은 공고면 null */
  getPosting: async (jobSummaryId: number): Promise<Recommendation | null> => {
    const response = await apiClient.get<Recommendation>(
      `/recommendation/postings/${jobSummaryId}`,
    );
    return response.status === NO_CONTENT ? null : response.data;
  },

  getWeights: async (): Promise<RecommendWeightsRes> => {
    const response = await apiClient.get<RecommendWeightsRes>(
      "/recommendation/weights",
    );
    return response.data;
  },

  getCompute: async (): Promise<RecommendCompute> => {
    const response = await apiClient.get<RecommendCompute>(
      "/recommendation/compute",
    );
    return response.data;
  },

  /** 이미 기다리거나 계산 중이면 그 상태를 줌 */
  compute: async (): Promise<RecommendCompute> => {
    const response = await apiClient.post<RecommendCompute>(
      "/recommendation/compute",
    );
    return response.data;
  },

  saveWeights: async (weights: RecommendWeights): Promise<void> => {
    await apiClient.put("/recommendation/weights", { weights });
  },
};
