import { apiClient } from "../utils/apiClient";
import { toFilterParams } from "../utils/companyFilter";
import type {
  CompanyFilter,
  CompanyProfileDetailView,
  CompanyProfileListView,
} from "../types/company";
import type { PagedResult } from "../types/jobSummary";

const PAGE_SIZE = 20;

export const companyService = {
  getCompanies: async (
    query: string,
    page: number,
    filter: CompanyFilter = {},
  ): Promise<PagedResult<CompanyProfileListView>> => {
    const response = await apiClient.get("/company-profiles", {
      params: {
        query: query || undefined,
        ...toFilterParams(filter),
        page,
        size: PAGE_SIZE,
      },
    });
    return response.data;
  },

  getIndustries: async (): Promise<string[]> => {
    const response = await apiClient.get("/company-profiles/industries");
    return response.data;
  },

  getCompany: async (id: number): Promise<CompanyProfileDetailView> => {
    const response = await apiClient.get(`/company-profiles/${id}`);
    return response.data;
  },
};
