import type {
  CurrentCompanyChoice,
  CurrentCompanyView,
  JobComparisonView,
  PensionWorkplaceSearch,
} from "../types/comparison";
import type {
  CompanyInterestLevel,
  JobEvent,
  JobPreference,
  JobRating,
} from "../types/jobCard";
import type { RatingQueueView } from "../types/jobSummary";
import { apiClient } from "../utils/apiClient";

export const jobCardService = {
  rate: async (jobSummaryId: number, rating: JobRating): Promise<void> => {
    await apiClient.put(`/member-job-summary/${jobSummaryId}/rating`, rating);
  },

  clearRating: async (jobSummaryId: number): Promise<void> => {
    await apiClient.delete(`/member-job-summary/${jobSummaryId}/rating`);
  },

  getRatingQueue: async (): Promise<RatingQueueView> => {
    const response = await apiClient.get<RatingQueueView>(
      "/member-job-summary/rating-queue",
    );
    return response.data;
  },

  /** 공고를 저장하고 그 회사의 관심 단계를 정함 */
  saveWithLevel: async (
    jobSummaryId: number,
    level: CompanyInterestLevel,
  ): Promise<void> => {
    await apiClient.put(`/member-job-summary/${jobSummaryId}/save-level`, {
      level,
    });
  },

  /** 회사의 단계만 지움. 제외를 풀 때 씀 */
  clearLevel: async (jobSummaryId: number): Promise<void> => {
    await apiClient.delete(`/member-job-summary/${jobSummaryId}/save-level`);
  },

  getPreference: async (): Promise<JobPreference> => {
    const response = await apiClient.get<JobPreference>(
      "/member-job-preference",
    );
    return response.data;
  },

  /** 내가 저장하거나 지원한 공고에 나온 기술 */
  getSkillCandidates: async (): Promise<string[]> => {
    const response = await apiClient.get<string[]>(
      "/member-job-preference/skill-candidates",
    );
    return response.data;
  },

  savePreference: async (preference: JobPreference): Promise<void> => {
    await apiClient.put("/member-job-preference", preference);
  },

  /** 고르거나 등록하지 않았으면 204 라 null */
  getCurrentCompany: async (): Promise<CurrentCompanyView | null> => {
    const response = await apiClient.get<CurrentCompanyView>(
      "/member-job-preference/current-company",
    );
    return response.status === 204 ? null : response.data;
  },

  searchWorkplaces: async (name: string): Promise<PensionWorkplaceSearch> => {
    const response = await apiClient.get<PensionWorkplaceSearch>(
      "/member-job-preference/current-company/workplaces",
      { params: { name } },
    );
    return response.data;
  },

  changeCurrentCompany: async (choice: CurrentCompanyChoice): Promise<void> => {
    await apiClient.put("/member-job-preference/current-company", choice);
  },

  clearCurrentCompany: async (): Promise<void> => {
    await apiClient.delete("/member-job-preference/current-company");
  },

  getComparison: async (jobSummaryId: number): Promise<JobComparisonView> => {
    const response = await apiClient.get<JobComparisonView>(
      `/job-summary/${jobSummaryId}/comparison`,
    );
    return response.data;
  },

  sendEvents: async (events: JobEvent[]): Promise<void> => {
    await apiClient.post("/member-job-events", events);
  },
};
