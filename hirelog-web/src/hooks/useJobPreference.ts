import { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import { companyService } from "../services/companyService";
import { jobCardService } from "../services/jobCardService";
import type { JobPreference } from "../types/jobCard";

export interface NamedCompany {
  id: number;
  name: string;
}

/** 고른 회사의 이름. 읽지 못하면 이름 없이 보임 */
const findCompany = async (id: number): Promise<NamedCompany> => {
  try {
    const { name } = await companyService.getCompany(id);
    return { id, name };
  } catch (error) {
    console.error("Failed to load current company", error);
    return { id, name: "이름을 불러오지 못한 회사" };
  }
};

/** 공고를 비교할 내 기준을 읽고 저장 */
export const useJobPreference = () => {
  const [preference, setPreference] = useState<JobPreference | null>(null);
  const [company, setCompany] = useState<NamedCompany | null>(null);
  const [hasFailed, setHasFailed] = useState(false);
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    let ignore = false;
    const load = async () => {
      try {
        const found = await jobCardService.getPreference();
        const id = found.currentCompanyProfileId;
        const current = id ? await findCompany(id) : null;
        if (ignore) return;
        setCompany(current);
        setPreference(found);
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
    company,
    setCompany,
    hasFailed,
    isSaving,
    save,
  };
};
