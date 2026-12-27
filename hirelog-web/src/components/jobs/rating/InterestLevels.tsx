import { useBookmark } from "../../../hooks/useBookmark";
import type { JobSummaryView } from "../../../types/jobSummary";
import { ToggleChip } from "../../common/ToggleChip";
import { INTERESTS } from "./ratingOptions";

/** 회사 관심 4단계. 단계는 회사에 붙고 평점과 달리 누르면 바로 저장 */
export const InterestLevels = ({ summary }: { summary: JobSummaryView }) => {
  const { isSaved, level, hasCompany, save, release } = useBookmark(summary);
  if (!hasCompany) return null;
  // 같은 회사의 다른 공고만 저장했으면 이 공고는 저장 전
  const current = isSaved || level === "EXCLUDED" ? level : null;
  return (
    <section>
      <h4 className="mb-2 text-sm font-bold text-gray-900">
        이 회사에 대한 관심
      </h4>
      <div className="flex flex-wrap gap-1.5">
        {INTERESTS.map((interest) => (
          <ToggleChip
            key={interest.level}
            selected={current === interest.level}
            onClick={() => {
              if (current !== interest.level) void save(interest.level);
            }}
          >
            {interest.label}
          </ToggleChip>
        ))}
      </div>
      {(isSaved || level === "EXCLUDED") && (
        <button
          type="button"
          onClick={() => void release()}
          className="mt-2 min-h-8 text-xs text-gray-500 underline"
        >
          {level === "EXCLUDED" ? "제외 해제" : "저장 해제"}
        </button>
      )}
    </section>
  );
};
