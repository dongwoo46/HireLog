import { create } from "zustand";
import type { CompanyInterestLevel } from "../types/jobCard";

interface CompanyInterestState {
  /** 이 화면에서 바꾼 단계. 같은 회사의 다른 공고 카드도 함께 바뀜 */
  changed: Record<number, CompanyInterestLevel | null>;
  change: (companyId: number, level: CompanyInterestLevel | null) => void;
}

export const useCompanyInterestStore = create<CompanyInterestState>((set) => ({
  changed: {},
  change: (companyId, level) =>
    set(({ changed }) => ({ changed: { ...changed, [companyId]: level } })),
}));
