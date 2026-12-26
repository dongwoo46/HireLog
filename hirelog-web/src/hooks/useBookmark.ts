import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import { jdSummaryService } from "../services/jdSummaryService";
import { useAuthStore } from "../store/authStore";
import type { JobSummaryView } from "../types/jobSummary";

/** 공고 카드의 저장 상태와 저장·해제 */
export const useBookmark = (summary: JobSummaryView) => {
  const navigate = useNavigate();
  const { isAuthenticated } = useAuthStore();
  const [isSaved, setIsSaved] = useState(summary.isSaved || false);
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    setIsSaved(Boolean(summary.isSaved));
  }, [summary.isSaved]);

  const toggle = async () => {
    if (isSaving) return;
    if (!isAuthenticated) {
      toast.info("저장은 로그인 후 사용할 수 있어요.");
      navigate("/login");
      return;
    }

    setIsSaving(true);
    try {
      if (isSaved) {
        await jdSummaryService.unsave(summary.id);
        setIsSaved(false);
        toast.info("저장을 해제했어요.");
      } else {
        await jdSummaryService.save(summary);
        setIsSaved(true);
        toast.success("저장했어요.");
      }
    } catch (error) {
      console.error("Failed to update bookmark", error);
      toast.error("저장 상태 변경에 실패했어요.");
    } finally {
      setIsSaving(false);
    }
  };

  return { isSaved, isAuthenticated, toggle };
};
