import { create } from "zustand";
import type { CompanyInterestLevel } from "../types/jobCard";
import { useAuthStore } from "./authStore";

interface CompanyInterestState {
  /** 목록을 읽은 뒤 이 화면에서 바꾼 단계. 같은 회사의 다른 공고 카드도 함께 바뀜 */
  changed: Record<number, CompanyInterestLevel | null>;
  change: (companyId: number, level: CompanyInterestLevel | null) => void;
  /** 목록을 새로 읽기 직전에 부름. 새 응답의 단계를 가리지 않게 함 */
  reset: () => void;
}

export const useCompanyInterestStore = create<CompanyInterestState>((set) => ({
  changed: {},
  change: (companyId, level) =>
    set(({ changed }) => ({ changed: { ...changed, [companyId]: level } })),
  reset: () => set({ changed: {} }),
}));

// 앞 회원이 고른 단계가 다음 회원에게 보이지 않게 함
useAuthStore.subscribe((state, previous) => {
  if (
    state.user?.id !== previous.user?.id ||
    state.isAuthenticated !== previous.isAuthenticated
  ) {
    useCompanyInterestStore.getState().reset();
  }
});
