import {
  useInfiniteQuery,
  useQueryClient,
  type InfiniteData,
} from "@tanstack/react-query";
import { useCallback, useEffect, useRef } from "react";
import { jdSummaryService } from "../services/jdSummaryService";
import { useAuthStore } from "../store/authStore";
import { useCompanyInterestStore } from "../store/companyInterestStore";
import type { JobSummarySearchReq, JobSummaryView } from "../types/jobSummary";
import type { RankingView } from "../types/recommendation";
import { JOB_SEARCH_KEY } from "../utils/jobListCache";

const PAGE_SIZE = 12;
const STALE_MS = 5 * 60 * 1000;

/** 화면 끝의 표시가 보이면 onReach 를 부름. onReach 가 바뀌면 다시 감시해, 표시가 계속 보여도 이어서 부름 */
const useReachEnd = (onReach: () => void) => {
  const sentinelRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const sentinel = sentinelRef.current;
    if (!sentinel) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0].isIntersecting) onReach();
      },
      { threshold: 0.1 },
    );
    observer.observe(sentinel);
    return () => observer.disconnect();
  }, [onReach]);

  return sentinelRef;
};

interface Page {
  items: JobSummaryView[];
  nextCursor: string | null;
  /** 추천순에만 있음 */
  ranking: RankingView | null;
}

type Pages = InfiniteData<Page, string | null>;

const fetchPage = async (
  req: JobSummarySearchReq,
  cursor: string | null,
): Promise<Page> => {
  // 새 응답의 관심 단계를 이 화면에서 바꾼 값이 가리지 않게 함
  if (!cursor) useCompanyInterestStore.getState().reset();
  const result = await jdSummaryService.search({
    ...req,
    size: PAGE_SIZE,
    cursor: cursor || undefined,
  });
  return {
    items: result?.items || [],
    nextCursor: (result?.hasNext && result.nextCursor) || null,
    ranking: result?.ranking || null,
  };
};

const withUnsaved = (data: Pages, id: number): Pages => ({
  ...data,
  pages: data.pages.map((page) => ({
    ...page,
    items: page.items.map((item) =>
      item.id === id
        ? { ...item, isSaved: false, memberSaveType: "UNSAVED" }
        : item,
    ),
  })),
});

/** 회원과 조건별로 보관. 상세에서 돌아오면 읽어 둔 쪽을 바로 보임 */
const useSearchPages = (req: JobSummarySearchReq) => {
  const { user, isAuthenticated, isInitialized } = useAuthStore();
  const queryKey = [JOB_SEARCH_KEY, isAuthenticated, user?.id ?? null, req];
  const query = useInfiniteQuery({
    queryKey,
    queryFn: ({ pageParam }) => fetchPage(req, pageParam),
    initialPageParam: null as string | null,
    getNextPageParam: (last) => last.nextCursor,
    // 로그인 확인 전에 읽으면 비회원 목록을 한 번 더 읽음
    enabled: isInitialized,
    staleTime: STALE_MS,
    refetchOnMount: true,
    retry: false,
  });
  return { query, queryKey };
};

/** 조건이 바뀌면 처음부터, 화면 끝에 닿으면 다음 쪽을 읽는 공고 목록 */
export const useJobSearch = (req: JobSummarySearchReq) => {
  const client = useQueryClient();
  const { query, queryKey } = useSearchPages(req);
  const { data, hasNextPage, isFetching, fetchNextPage } = query;

  const fetchMore = useCallback(async () => {
    // 뒤에서 다시 읽는 중에 다음 쪽을 부르면 그 읽기가 취소됨
    if (!hasNextPage || isFetching) return;
    await fetchNextPage();
  }, [hasNextPage, isFetching, fetchNextPage]);

  const markUnsaved = (id: number) =>
    client.setQueryData<Pages>(
      queryKey,
      (prev) => prev && withUnsaved(prev, id),
    );

  const reload = () => {
    window.scrollTo({ top: 0 });
    void client.resetQueries({ queryKey });
  };

  // 실패하면 저절로 되풀이하지 않고 사람이 다시 누르게 함
  const hasMoreFailed = query.isFetchNextPageError;
  const reachEnd = useCallback(() => {
    if (!hasMoreFailed) void fetchMore();
  }, [hasMoreFailed, fetchMore]);
  const sentinelRef = useReachEnd(reachEnd);
  return {
    jds: data?.pages.flatMap((page) => page.items) ?? [],
    isLoading: query.isPending,
    hasFailed: query.isError && !data,
    isFetchingMore: query.isFetchingNextPage,
    hasMoreFailed,
    onRetryMore: fetchMore,
    hasNext: hasNextPage,
    sentinelRef,
    markUnsaved,
    ranking: data?.pages.at(-1)?.ranking ?? null,
    onReload: reload,
  };
};
