import { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import { jobCardService } from "../services/jobCardService";
import type { JobRating } from "../types/jobCard";

/** 한 공고의 내 평점. 저장에 실패하면 이전 값으로 되돌림 */
export const useJobRating = (
  jobSummaryId: number,
  saved?: JobRating | null,
) => {
  const [rating, setRating] = useState<JobRating | null>(saved ?? null);
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    setRating(saved ?? null);
  }, [saved]);

  /** @returns 저장했으면 true */
  const save = useCallback(
    async (next: JobRating | null): Promise<boolean> => {
      setIsSaving(true);
      setRating(next);
      try {
        await (next
          ? jobCardService.rate(jobSummaryId, next)
          : jobCardService.clearRating(jobSummaryId));
        // 별을 연달아 눌러도 알림은 하나
        toast.success(next ? "평점을 저장했어요." : "평점을 지웠어요.", {
          toastId: `job-rating-${next ? "saved" : "cleared"}-${jobSummaryId}`,
          autoClose: 1500,
        });
        return true;
      } catch (error) {
        console.error("Failed to save rating", error);
        setRating(rating);
        toast.error("평점을 저장하지 못했어요. 다시 눌러 주세요.");
        return false;
      } finally {
        setIsSaving(false);
      }
    },
    [jobSummaryId, rating],
  );

  return { rating, isSaving, save };
};
