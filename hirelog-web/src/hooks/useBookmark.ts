import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import { jdSummaryService } from "../services/jdSummaryService";
import { jobCardService } from "../services/jobCardService";
import { useAuthStore } from "../store/authStore";
import { useCompanyInterestStore } from "../store/companyInterestStore";
import type { CompanyInterestLevel } from "../types/jobCard";
import type { JobSummaryView } from "../types/jobSummary";

/** 공고 카드의 저장 상태와 관심 단계. 단계는 회사에 붙어 같은 회사의 카드가 함께 바뀜 */
export const useBookmark = (summary: JobSummaryView) => {
  const navigate = useNavigate();
  const { isAuthenticated } = useAuthStore();
  const { changed, change } = useCompanyInterestStore();
  const [isSaved, setIsSaved] = useState(summary.isSaved || false);
  const [isApplied, setIsApplied] = useState(
    summary.memberSaveType === "APPLY",
  );
  const [isSaving, setIsSaving] = useState(false);
  const companyId = summary.company?.id ?? summary.companyProfileId ?? null;
  const level =
    companyId !== null && companyId in changed
      ? changed[companyId]
      : (summary.interestLevel ?? null);

  useEffect(() => {
    setIsSaved(Boolean(summary.isSaved));
    setIsApplied(summary.memberSaveType === "APPLY");
  }, [summary.isSaved, summary.memberSaveType]);

  const run = async (request: () => Promise<void>) => {
    if (isSaving) return;
    if (!isAuthenticated) {
      toast.info("저장은 로그인 후 사용할 수 있어요.");
      navigate("/login");
      return;
    }
    setIsSaving(true);
    try {
      await request();
    } catch (error) {
      console.error("Failed to update bookmark", error);
      toast.error("저장 상태 변경에 실패했어요.");
    } finally {
      setIsSaving(false);
    }
  };

  /** 회사를 모르는 공고는 단계 없이 저장 */
  const save = (next: CompanyInterestLevel | null) =>
    run(async () => {
      if (next && companyId !== null) {
        await jobCardService.saveWithLevel(summary.id, next);
        change(companyId, next);
      } else {
        await jdSummaryService.save(summary);
      }
      const isExcluded = next === "EXCLUDED";
      // 지원한 공고는 제외해도 내 공고에 남음
      setIsSaved(!isExcluded || isApplied);
      toast.success(
        isExcluded
          ? "제외했어요. 이 회사 공고는 다음부터 목록에 나오지 않아요."
          : "저장했어요.",
      );
    });

  const includeAgain = () =>
    run(async () => {
      await jobCardService.clearLevel(summary.id);
      if (companyId !== null) change(companyId, null);
      toast.info("제외를 풀었어요.");
    });

  const unsave = () =>
    run(async () => {
      const remaining = await jdSummaryService.unsave(summary.id);
      if (companyId !== null) change(companyId, remaining);
      setIsSaved(false);
      setIsApplied(false);
      toast.info("저장을 해제했어요.");
    });

  return {
    isSaved,
    level,
    hasCompany: companyId !== null,
    save,
    /** 제외한 회사면 제외를 풀고, 아니면 저장을 해제 */
    release: level === "EXCLUDED" ? includeAgain : unsave,
  };
};
