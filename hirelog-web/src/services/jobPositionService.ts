import { apiClient } from "../utils/apiClient";

export interface PositionOption {
  id: number;
  name: string;
}

// 직무는 60개 남짓. 한 번에 모두 받음
const PAGE_SIZE = 200;

export const jobPositionService = {
  /** 쓰는 중인 직무 전체. 이름순 */
  findAll: async (): Promise<PositionOption[]> => {
    const response = await apiClient.get<{ items: PositionOption[] }>(
      "/position",
      { params: { status: "ACTIVE", size: PAGE_SIZE } },
    );
    return [...response.data.items].sort((a, b) =>
      a.name.localeCompare(b.name),
    );
  },

  /** 관리자 전용 */
  correct: async (jobId: number, positionId: number): Promise<void> => {
    await apiClient.patch(`/job-summary/${jobId}/position`, { positionId });
  },
};
