import { create } from "zustand";
import { authService } from "../services/auth";
import { memberService } from "../services/memberService";
import type { MemberDetailView } from "../types/member";
import { queryClient } from "../utils/queryClient";

export type User = MemberDetailView;

interface AuthState {
  isAuthenticated: boolean;
  user: User | null;
  isInitialized: boolean;

  // Actions
  login: () => void;
  logout: () => Promise<void>;
  checkAuth: () => Promise<void>;
  setUser: (user: User | null) => void;
  setAuthenticated: (isAuthenticated: boolean) => void;
}

export const useAuthStore = create<AuthState>((set, get) => ({
  isAuthenticated: false,
  user: null,
  isInitialized: false,

  login: () => set({ isAuthenticated: true }),

  logout: async () => {
    try {
      await authService.logout();
    } catch (error) {
      console.error("Logout failed", error);
    } finally {
      // 같은 탭에서 다른 회원이 로그인하면 앞 사람의 비중과 추천이 보임
      queryClient.clear();
      set({ isAuthenticated: false, user: null });
    }
  },

  checkAuth: async () => {
    try {
      // Just try to get member info.
      // If 401 occurs, apiClient interceptor will handle one refresh and retry this call.
      const userData = await memberService.getMe();
      const previous = get().user;
      // 로그아웃하지 않고 다른 계정으로 로그인한 때
      if (previous && previous.id !== userData.id) queryClient.clear();
      set({
        isAuthenticated: true,
        isInitialized: true,
        user: userData,
      });
    } catch (error) {
      // 로그인하지 않은 방문자도 여기로 옴
      console.warn("Not logged in", error);
      if (get().user) queryClient.clear();
      set({ isAuthenticated: false, user: null, isInitialized: true });
    }
  },

  setUser: (user) => set({ user }),
  setAuthenticated: (isAuthenticated) => set({ isAuthenticated }),
}));
