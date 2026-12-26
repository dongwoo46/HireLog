import { useNavigate } from "react-router-dom";
import { TbBookmark, TbBookmarkFilled } from "react-icons/tb";
import { useBookmark } from "../hooks/useBookmark";
import type { JobSummaryView } from "../types/jobSummary";
import { JobCardTags, JobCardTechStack } from "./jobs/JobCardTags";

interface Props {
  summary: JobSummaryView;
}

export const JobSummaryCard = ({ summary }: Props) => {
  const navigate = useNavigate();
  const { isSaved, isAuthenticated, toggle } = useBookmark(summary);

  const handleBookmark = (e: React.MouseEvent) => {
    e.stopPropagation();
    toggle();
  };

  return (
    <div
      onClick={() => navigate(`/jd/${summary.id}`)}
      className="flex h-full cursor-pointer flex-col rounded-xl border border-gray-100 bg-white p-4 transition-all duration-300 hover:-translate-y-1 hover:shadow-lg sm:rounded-2xl sm:p-6"
    >
      <div>
        <div className="mb-3 flex items-start justify-between sm:mb-5">
          <div className="flex min-w-0 flex-1 flex-col gap-1 sm:gap-2">
            <h3 className="min-h-[2.3rem] text-sm font-bold leading-tight text-gray-900 sm:min-h-[3.4rem] sm:text-lg">
              {summary.brandPositionName}
            </h3>
            <span className="truncate text-xs font-medium text-gray-500 sm:text-sm">
              {summary.brandName}
            </span>
          </div>

          <button
            onClick={handleBookmark}
            className="text-gray-300 transition-colors hover:text-[#4CDFD5]"
            title={isAuthenticated ? "저장" : "로그인 필요"}
          >
            {isSaved ? (
              <TbBookmarkFilled className="h-4 w-4 text-[#4CDFD5] sm:h-[22px] sm:w-[22px]" />
            ) : (
              <TbBookmark className="h-4 w-4 sm:h-[22px] sm:w-[22px]" />
            )}
          </button>
        </div>

        <JobCardTags summary={summary} />
        <JobCardTechStack summary={summary} />
      </div>

      <div className="mt-auto flex items-center justify-end border-t border-gray-100 pt-3 text-[10px] text-gray-400 sm:pt-4 sm:text-xs">
        <span>
          {summary.createdAt?.slice(0, 10).replace(/-/g, ".") || "2024.01.01"}
        </span>
      </div>
    </div>
  );
};
