import type { RefObject } from "react";
import { recordJobEvent, useShownEvents } from "../../hooks/useJobEvents";
import type {
  JobSummarySearchReq,
  JobSummaryView,
} from "../../types/jobSummary";
import { JobSummaryCard } from "../JobSummaryCard";
import { appliedFilters } from "./filterLabels";

interface Props {
  req: JobSummarySearchReq;
  jds: JobSummaryView[];
  isLoading: boolean;
  hasFailed: boolean;
  isFetchingMore: boolean;
  hasNext: boolean;
  sentinelRef: RefObject<HTMLDivElement | null>;
}

const Message = ({ children }: { children: string }) => (
  <p className="rounded-xl border border-dashed border-gray-200 bg-white px-4 py-24 text-center text-sm text-gray-500">
    {children}
  </p>
);

const JobCards = ({ req, jds }: Pick<Props, "req" | "jds">) => {
  const context = {
    sortBy: req.sortBy,
    filtered: Boolean(req.keyword) || appliedFilters(req).length > 0,
  };
  const observe = useShownEvents(context);
  return (
    <ul className="grid gap-3.5 md:grid-cols-2">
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
            onOpen={() =>
              recordJobEvent({
                jobSummaryId: jd.id,
                kind: "OPENED",
                position,
                ...context,
              })
            }
          />
        </li>
      ))}
    </ul>
  );
};

const ListEnd = ({
  isFetchingMore,
  hasReachedEnd,
}: {
  isFetchingMore: boolean;
  hasReachedEnd: boolean;
}) => {
  if (!isFetchingMore && !hasReachedEnd) return null;
  return (
    <p className="py-6 text-center text-sm text-gray-500">
      {isFetchingMore ? "더 불러오는 중이에요." : "모든 공고를 불러왔어요."}
    </p>
  );
};

/** 공고 목록과 그 상태. 끝의 표시가 보이면 다음 쪽을 읽음 */
export const JobResults = ({
  req,
  jds,
  isLoading,
  hasFailed,
  isFetchingMore,
  hasNext,
  sentinelRef,
}: Props) => (
  <>
    {isLoading && <Message>공고를 불러오는 중이에요.</Message>}
    {hasFailed && (
      <Message>공고를 불러오지 못했어요. 잠시 뒤에 다시 열어 주세요.</Message>
    )}
    {!isLoading && !hasFailed && jds.length === 0 && (
      <Message>조건에 맞는 공고가 없어요. 조건을 줄여 보세요.</Message>
    )}
    {jds.length > 0 && <JobCards req={req} jds={jds} />}

    <div ref={sentinelRef} className="h-10" />
    <ListEnd
      isFetchingMore={isFetchingMore}
      hasReachedEnd={!hasNext && !isLoading && jds.length > 0}
    />
  </>
);
