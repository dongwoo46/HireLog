import { useShownEvents } from "../../hooks/useJobEvents";
import type { JobScreen } from "../../types/jobCard";
import type { JobSummaryView } from "../../types/jobSummary";
import { JobSummaryCard } from "../JobSummaryCard";

interface Props {
  jds: JobSummaryView[];
  screen: JobScreen;
  sortBy?: string;
  filtered?: boolean;
  /** 열 수를 정하는 클래스 */
  className?: string;
}

/** 공고 카드 목록. 보인 카드와 카드를 연 자리를 기록 */
export const JobCardList = ({
  jds,
  screen,
  sortBy,
  filtered,
  className = "lg:grid-cols-2",
}: Props) => {
  const observe = useShownEvents({ screen, sortBy, filtered });
  return (
    <ul className={`grid gap-3.5 ${className}`}>
      {jds.map((jd, position) => (
        <li
          key={jd.id}
          ref={observe}
          data-job-id={jd.id}
          data-position={position}
          className="min-w-0"
        >
          <JobSummaryCard
            summary={jd}
            openedFrom={{ screen, position, sortBy, filtered }}
          />
        </li>
      ))}
    </ul>
  );
};
