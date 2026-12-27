import { useCallback, useEffect, useRef, useState } from "react";
import { jdSummaryService } from "../services/jdSummaryService";
import { useCompanyInterestStore } from "../store/companyInterestStore";
import type { JobSummarySearchReq, JobSummaryView } from "../types/jobSummary";
import type { RankingView } from "../types/recommendation";

const PAGE_SIZE = 12;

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
  /** 이 목록을 읽은 조건 */
  req: JobSummarySearchReq | null;
  items: JobSummaryView[];
  hasNext: boolean;
  nextCursor: string | null;
  /** 추천순에만 있음 */
  ranking: RankingView | null;
}

const EMPTY_PAGE: Page = {
  req: null,
  items: [],
  hasNext: false,
  nextCursor: null,
  ranking: null,
};

const fetchPage = async (
  req: JobSummarySearchReq,
  cursor?: string | null,
): Promise<Page> => {
  const result = await jdSummaryService.search({
    ...req,
    size: PAGE_SIZE,
    cursor: cursor || undefined,
  });
  return {
    req,
    items: result?.items || [],
    hasNext: result?.hasNext || false,
    nextCursor: result?.nextCursor || null,
    ranking: result?.ranking || null,
  };
};

const withUnsaved = (page: Page, id: number): Page => ({
  ...page,
  items: page.items.map((item) =>
    item.id === id
      ? { ...item, isSaved: false, memberSaveType: "UNSAVED" }
      : item,
  ),
});

/** 조건이 바뀌면 처음부터, 화면 끝에 닿으면 다음 쪽을 읽는 공고 목록. req 는 내용이 같으면 같은 객체여야 함 */
export const useJobSearch = (req: JobSummarySearchReq) => {
  const [page, setPage] = useState(EMPTY_PAGE);
  const [isLoading, setIsLoading] = useState(true);
  /** 다음 쪽을 읽는 중이거나 읽지 못한 조건 */
  const [fetchingFor, setFetchingFor] = useState<JobSummarySearchReq | null>(
    null,
  );
  const [failedFor, setFailedFor] = useState<JobSummarySearchReq | null>(null);
  const [hasFailed, setHasFailed] = useState(false);
  /** 같은 조건으로 처음부터 다시 읽은 횟수 */
  const [reloads, setReloads] = useState(0);

  useEffect(() => {
    let cancelled = false;
    const fetchFirst = async () => {
      setIsLoading(true);
      setPage(EMPTY_PAGE);
      setHasFailed(false);
      useCompanyInterestStore.getState().reset();
      try {
        const first = await fetchPage(req);
        if (!cancelled) setPage(first);
      } catch (error) {
        console.error(error);
        if (!cancelled) setHasFailed(true);
      } finally {
        if (!cancelled) setIsLoading(false);
      }
    };
    fetchFirst();
    return () => {
      cancelled = true;
    };
  }, [req, reloads]);

  const { hasNext, nextCursor } = page;
  const isFetchingMore = fetchingFor === req;
  const hasMoreFailed = failedFor === req;
  const fetchMore = useCallback(async () => {
    // 조건이 바뀐 직후에는 앞 목록의 커서를 쥐고 있음
    if (page.req !== req) return;
    if (!hasNext || isFetchingMore || isLoading) return;
    setFetchingFor(req);
    setFailedFor(null);
    try {
      const next = await fetchPage(req, nextCursor);
      // 읽는 사이 조건이 바뀌었거나 새 순위로 다시 읽었으면 옛 목록의 공고라 버림
      setPage((prev) =>
        prev.req === req && prev.nextCursor === nextCursor
          ? { ...next, items: [...prev.items, ...next.items] }
          : prev,
      );
    } catch (error) {
      console.error(error);
      setFailedFor(req);
    } finally {
      setFetchingFor((current) => (current === req ? null : current));
    }
  }, [page.req, hasNext, isFetchingMore, isLoading, nextCursor, req]);

  const markUnsaved = useCallback(
    (id: number) => setPage((prev) => withUnsaved(prev, id)),
    [],
  );

  const reload = useCallback(() => {
    window.scrollTo({ top: 0 });
    setReloads((count) => count + 1);
  }, []);

  // 실패하면 저절로 되풀이하지 않고 사람이 다시 누르게 함
  const reachEnd = useCallback(() => {
    if (!hasMoreFailed) void fetchMore();
  }, [hasMoreFailed, fetchMore]);
  const sentinelRef = useReachEnd(reachEnd);
  return {
    jds: page.items,
    isLoading,
    hasFailed,
    isFetchingMore,
    hasMoreFailed,
    onRetryMore: fetchMore,
    hasNext,
    sentinelRef,
    markUnsaved,
    ranking: page.ranking,
    onReload: reload,
  };
};
