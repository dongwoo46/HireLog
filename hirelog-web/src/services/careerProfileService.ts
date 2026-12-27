import { apiClient } from "../utils/apiClient";

/** 올린 적이 없으면 둘 다 null */
export interface CareerProfileStatus {
  createdOn: string | null;
  uploadedAt: string | null;
}

export const careerProfileService = {
  getStatus: async (): Promise<CareerProfileStatus> => {
    const response = await apiClient.get<CareerProfileStatus>(
      "/member-career-profile",
    );
    return response.data;
  },

  upload: async (file: Record<string, unknown>): Promise<void> => {
    await apiClient.put("/member-career-profile", file);
  },
};
