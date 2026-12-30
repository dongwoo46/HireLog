import { apiClient } from "../utils/apiClient";

/** 올리거나 동기화한 적이 없으면 null */
export interface CareerProfileStatus {
  createdOn: string | null;
  uploadedAt: string | null;
  lastSyncedAt: string | null;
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
