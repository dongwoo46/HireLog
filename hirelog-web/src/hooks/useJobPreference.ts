import { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import { jobCardService } from "../services/jobCardService";
import type { JobPreference } from "../types/jobCard";

/** 공고를 비교할 내 기준을 읽고 저장 */
export const useJobPreference = () => {
  const [preference, setPreference] = useState<JobPreference | null>(null);
  const [hasFailed, setHasFailed] = useState(false);
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    let ignore = false;
    const load = async () => {
      try {
        const found = await jobCardService.getPreference();
        if (!ignore) setPreference(found);
      } catch (error) {
        console.error("Failed to load job preference", error);
        if (!ignore) setHasFailed(true);
      }
    };
    void load();
    return () => {
      ignore = true;
    };
  }, []);

  const save = useCallback(async (next: JobPreference) => {
    setIsSaving(true);
    try {
      await jobCardService.savePreference(next);
      toast.success("내 기준을 저장했어요.");
    } catch (error) {
      console.error("Failed to save job preference", error);
      toast.error("내 기준을 저장하지 못했어요. 다시 눌러 주세요.");
    } finally {
      setIsSaving(false);
    }
  }, []);

  return {
    preference,
    setPreference,
    hasFailed,
    isSaving,
    save,
  };
};
