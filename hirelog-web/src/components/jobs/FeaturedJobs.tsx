import { useEffect, useState } from "react";
import { jdSummaryService } from "../../services/jdSummaryService";
import type { JobSummaryView } from "../../types/jobSummary";
import { JobSummaryCard } from "../JobSummaryCard";

const COUNT = 3;

/** 첫 화면의 최근 공고. 로그인한 뒤에만 그려야 함 */
export const FeaturedJobs = () => {
  const [jds, setJds] = useState<JobSummaryView[]>([]);

  useEffect(() => {
    const loadFeatured = async () => {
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

  return (
    <div className="grid grid-cols-1 gap-6 sm:grid-cols-3 md:gap-8">
      {jds.length > 0
        ? jds.map((jd) => <JobSummaryCard key={jd.id} summary={jd} />)
        : Array.from({ length: COUNT }, (_, index) => (
            <div
              key={index}
              className="h-80 rounded-3xl border border-gray-100 bg-white shadow-sm"
            />
          ))}
    </div>
  );
};
