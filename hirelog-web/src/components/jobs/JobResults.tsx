import type { ReactNode, RefObject } from "react";
import { Link } from "react-router-dom";
import type {
  JobSummarySearchReq,
  JobSummaryView,
} from "../../types/jobSummary";
import type { RecommendComputeState } from "../../hooks/useRecommendCompute";
import type { RankingView } from "../../types/recommendation";
import { NOT_COMPUTED } from "../../utils/recommendCompute";
import { usedSort } from "../../utils/jobSearchFilter";
import { appliedFilters } from "./filterLabels";
import { JobCardList } from "./JobCardList";
import { PreferenceHint } from "./PreferenceHint";
import { RankingNotice } from "./RankingNotice";

interface Props {
  req: JobSummarySearchReq;
  jds: JobSummaryView[];
  isLoading: boolean;
  hasFailed: boolean;
  isFetchingMore: boolean;
  hasMoreFailed: boolean;
  hasNext: boolean;
  onRetryMore: () => void;
  sentinelRef: RefObject<HTMLDivElement | null>;
  ranking: RankingView | null;
  recommend: RecommendComputeState;
  onReload: () => void;
}

const Message = ({ children }: { children: ReactNode }) => (
  <p className="rounded-xl border border-dashed border-gray-200 bg-white px-4 py-24 text-center text-sm text-gray-500">
    {children}
  </p>
);

const NoMatch = ({ req }: Pick<Props, "req">) => (
  <Message>
    조건에 맞는 공고가 없어요. 조건을 줄여 보세요.
    {req.recommendLevels && (
      <>
        <br />
        추천 단계는 추천을 계산한 모집 중 공고에만 있어요.
      </>
    )}
    {(req.matchesMySkills || req.matchesMyYears) && (
      <>
        <br />내 기술과 연차를 적지 않았으면 맞는 공고도 없어요.{" "}
        <Link to="/profile" className="font-semibold text-[#1f7f7b] underline">
          프로필에서 적기
        </Link>
      </>
    )}
  </Message>
);

/** 보일 공고가 없는 까닭 */
const EmptyList = ({
  req,
  isLoading,
  hasFailed,
  isNotComputed,
}: Pick<Props, "req" | "isLoading" | "hasFailed"> & {
  /** 추천을 계산한 적이 없는지. 상태를 읽지 못했으면 false */
  isNotComputed: boolean;
}) => {
  if (isLoading) return <Message>공고를 불러오는 중이에요.</Message>;
  if (hasFailed)
    return (
      <Message>공고를 불러오지 못했어요. 잠시 뒤에 다시 열어 주세요.</Message>
    );
  if (req.recommendLevels && isNotComputed)
    return <Message>{NOT_COMPUTED}</Message>;
  return <NoMatch req={req} />;
};

const ListEnd = ({
  isFetchingMore,
  hasMoreFailed,
  onRetryMore,
  hasReachedEnd,
}: Pick<Props, "isFetchingMore" | "hasMoreFailed" | "onRetryMore"> & {
  hasReachedEnd: boolean;
}) => {
  if (hasMoreFailed) {
    return (
      <p className="py-6 text-center text-sm text-gray-500">
        더 불러오지 못했어요.{" "}
        <button
          type="button"
          onClick={onRetryMore}
          className="font-semibold text-[#1f7f7b] underline"
        >
          다시 불러오기
        </button>
      </p>
    );
  }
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
  hasNext,
  sentinelRef,
  ranking,
  recommend,
  onReload,
  ...more
}: Props) => (
  <>
    <PreferenceHint />
    {ranking && (
      <RankingNotice
        ranking={ranking}
        recommend={recommend}
        onReload={onReload}
      />
    )}
    {jds.length === 0 && (
      <EmptyList
        req={req}
        isLoading={isLoading}
        hasFailed={hasFailed}
        isNotComputed={recommend.compute?.rankedUntil === null}
      />
    )}
    {jds.length > 0 && (
      <JobCardList
        jds={jds}
        screen="LIST"
        sortBy={usedSort(req)}
        filtered={Boolean(req.keyword) || appliedFilters(req).length > 0}
      />
    )}

    <div ref={sentinelRef} className="h-10" />
    <ListEnd
      {...more}
      hasReachedEnd={!hasNext && !isLoading && jds.length > 0}
    />
  </>
);
