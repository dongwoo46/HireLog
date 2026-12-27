import { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import { jobCardService } from "../services/jobCardService";
import type { JobRating } from "../types/jobCard";
import type { RatingQueueView } from "../types/jobSummary";

/** 이어서 평가할 공고를 한 건씩. 건너뛴 공고는 이번 차례의 맨 뒤로 */
export const useRatingQueue = () => {
  const [queue, setQueue] = useState<RatingQueueView | null>(null);
  const [hasFailed, setHasFailed] = useState(false);
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    let ignore = false;
    jobCardService
      .getRatingQueue()
      .then((found) => {
        if (!ignore) setQueue(found);
      })
      .catch((error) => {
        console.error("Failed to load rating queue", error);
        if (!ignore) setHasFailed(true);
      });
    return () => {
      ignore = true;
    };
  }, []);

  const skip = useCallback(
    () =>
      setQueue((prev) => {
        if (!prev) return prev;
        const [first, ...rest] = prev.items;
        return { ...prev, items: [...rest, first] };
      }),
    [],
  );

  const rate = useCallback(async (id: number, rating: JobRating) => {
    setIsSaving(true);
    try {
      await jobCardService.rate(id, rating);
      setQueue(
        (prev) =>
          prev && {
            ...prev,
            rated: prev.rated + 1,
            items: prev.items.filter((item) => item.id !== id),
          },
      );
    } catch (error) {
      console.error("Failed to save rating", error);
      toast.error("평점을 저장하지 못했어요. 다시 눌러 주세요.");
    } finally {
      setIsSaving(false);
    }
  }, []);

  return { queue, hasFailed, isSaving, skip, rate };
};
