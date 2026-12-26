import { apiClient } from "../utils/apiClient";
import type {
  CompanyProfileDetailView,
  CompanyProfileListView,
} from "../types/company";
import type { PagedResult } from "../types/jobSummary";

const PAGE_SIZE = 20;

export const companyService = {
  getCompanies: async (
    query: string,
    page: number,
  ): Promise<PagedResult<CompanyProfileListView>> => {
    const response = await apiClient.get("/company-profiles", {
      params: { query: query || undefined, page, size: PAGE_SIZE },
    });
    return response.data;
  },

  getCompany: async (id: number): Promise<CompanyProfileDetailView> => {
    const response = await apiClient.get(`/company-profiles/${id}`);
    return response.data;
  },
};
