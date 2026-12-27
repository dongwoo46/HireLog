import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { jobCardService } from "../../services/jobCardService";
import { useAuthStore } from "../../store/authStore";
import type { JobPreference } from "../../types/jobCard";
import { isEmptyPreference } from "../../utils/jobCard";

/** 내 기준을 하나도 적지 않은 회원에게 목록 위에서 한 번 알림 */
export const PreferenceHint = () => {
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const [preference, setPreference] = useState<JobPreference | null>(null);

  useEffect(() => {
    if (!isAuthenticated) return;
    let ignore = false;
    jobCardService
      .getPreference()
      .then((found) => {
        if (!ignore) setPreference(found);
      })
      // 안내를 못 보일 뿐이라 화면에는 알리지 않음
      .catch((error) => console.error("Failed to load job preference", error));
    return () => {
      ignore = true;
    };
  }, [isAuthenticated]);

  if (!isAuthenticated || !preference || !isEmptyPreference(preference)) {
    return null;
  }
  return (
    <p className="mb-3 rounded-xl border border-[#3FB6B2]/40 bg-[#3FB6B2]/10 px-4 py-3 text-sm text-gray-700">
      내 기술과 지금 회사를 적으면 카드에서 나와 맞는지, 지금보다 나은지 보여
      줘요.{" "}
      <Link to="/profile" className="font-bold text-[#1f7f7b] underline">
        내 기준 적기
      </Link>
    </p>
  );
};
