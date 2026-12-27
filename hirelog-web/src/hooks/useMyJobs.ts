import { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import { jdSummaryService } from "../services/jdSummaryService";
import { useCompanyInterestStore } from "../store/companyInterestStore";
import type { JobSummaryView } from "../types/jobSummary";

export type MyJobsFilter = "SAVED" | "APPLY";

const PAGE_SIZE = 20;

/** 내가 저장하거나 지원한 공고. 창이 열려 있을 때만 읽음 */
export const useMyJobs = (
  isOpen: boolean,
  filter: MyJobsFilter,
  onUnsaved: (id: number) => void,
) => {
  const changeInterest = useCompanyInterestStore(({ change }) => change);
  const [items, setItems] = useState<JobSummaryView[]>([]);
  const [loading, setLoading] = useState(false);
  const [unsavingId, setUnsavingId] = useState<number | null>(null);

  useEffect(() => {
    if (!isOpen) return;
    const fetchItems = async () => {
      setLoading(true);
      try {
        const result =
          filter === "SAVED"
            ? await jdSummaryService.getMySaves(0, PAGE_SIZE)
            : await jdSummaryService.getMyApplies(0, PAGE_SIZE, undefined);
        setItems(result.items || []);
      } catch (error) {
        console.error(error);
      } finally {
        setLoading(false);
      }
    };
    fetchItems();
  }, [isOpen, filter]);

  const unsave = useCallback(
    async (id: number) => {
      if (unsavingId === id) return;
      setUnsavingId(id);
      try {
        const remaining = await jdSummaryService.unsave(id);
        const companyId = items.find(
          (item) => item.id === id,
        )?.companyProfileId;
        if (companyId) changeInterest(companyId, remaining);
        setItems((prev) => prev.filter((item) => item.id !== id));
        onUnsaved(id);
        toast.info("저장을 해제했습니다.");
      } catch (error) {
        console.error(error);
        toast.error("저장 해제에 실패했습니다.");
      } finally {
        setUnsavingId(null);
      }
    },
    [unsavingId, onUnsaved, items, changeInterest],
  );

  return { items, loading, unsavingId, unsave };
};
