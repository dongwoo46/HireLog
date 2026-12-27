import { useEffect, useState } from "react";
import { jdSummaryService } from "../../services/jdSummaryService";
import { useCompanyInterestStore } from "../../store/companyInterestStore";
import type { JobSummaryView } from "../../types/jobSummary";
import { JobCardList } from "./JobCardList";

const COUNT = 3;

/** 첫 화면의 최근 공고. 로그인한 뒤에만 그려야 함 */
export const FeaturedJobs = () => {
  const [jds, setJds] = useState<JobSummaryView[]>([]);

  useEffect(() => {
    const loadFeatured = async () => {
      useCompanyInterestStore.getState().reset();
      try {
        const result = await jdSummaryService.search({
          size: COUNT,
          sortBy: "CREATED_AT_DESC",
        });
        setJds(result?.items || []);
      } catch (error) {
        console.error("Failed to load featured JDs", error);
      }
    };
    loadFeatured();
  }, []);

  if (jds.length > 0) {
    return (
      <JobCardList
        jds={jds}
        screen="MAIN"
        sortBy="CREATED_AT_DESC"
        className="lg:grid-cols-3"
      />
    );
  }
  return (
    <div className="grid gap-3.5 lg:grid-cols-3">
      {Array.from({ length: COUNT }, (_, index) => (
        <div
          key={index}
          className="h-80 rounded-3xl border border-gray-100 bg-white shadow-sm"
        />
      ))}
    </div>
  );
};
