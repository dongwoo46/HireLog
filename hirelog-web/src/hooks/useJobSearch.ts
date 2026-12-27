import { useCallback, useEffect, useRef, useState } from "react";
import { jdSummaryService } from "../services/jdSummaryService";
import type { JobSummarySearchReq, JobSummaryView } from "../types/jobSummary";

const PAGE_SIZE = 12;

/** 화면 끝의 표시가 보이면 onReach 를 부름. 감시는 처음 한 번만 등록 */
const useReachEnd = (onReach: () => void) => {
  const sentinelRef = useRef<HTMLDivElement>(null);
  const onReachRef = useRef(onReach);

  useEffect(() => {
    onReachRef.current = onReach;
  }, [onReach]);

  useEffect(() => {
    const sentinel = sentinelRef.current;
    if (!sentinel) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0].isIntersecting) onReachRef.current();
      },
      { threshold: 0.1 },
    );
    observer.observe(sentinel);
    return () => observer.disconnect();
  }, []);

  return sentinelRef;
};

interface Page {
  items: JobSummaryView[];
  hasNext: boolean;
  nextCursor: string | null;
}

const EMPTY_PAGE: Page = { items: [], hasNext: false, nextCursor: null };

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
    items: result?.items || [],
    hasNext: result?.hasNext || false,
    nextCursor: result?.nextCursor || null,
  };
};

/** 조건이 바뀌면 처음부터, 화면 끝에 닿으면 다음 쪽을 읽는 공고 목록. req 는 내용이 같으면 같은 객체여야 함 */
export const useJobSearch = (req: JobSummarySearchReq) => {
  const [page, setPage] = useState(EMPTY_PAGE);
  const [isLoading, setIsLoading] = useState(true);
  const [isFetchingMore, setIsFetchingMore] = useState(false);
  const [hasFailed, setHasFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    const fetchFirst = async () => {
      setIsLoading(true);
      setPage(EMPTY_PAGE);
      setHasFailed(false);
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
  }, [req]);

  const { hasNext, nextCursor } = page;
  const fetchMore = useCallback(async () => {
    if (!hasNext || isFetchingMore || isLoading) return;
    setIsFetchingMore(true);
    try {
      const next = await fetchPage(req, nextCursor);
      // 읽는 사이 조건이 바뀌었으면 옛 조건의 공고라 버림
      setPage((prev) =>
        prev.nextCursor === nextCursor
          ? { ...next, items: [...prev.items, ...next.items] }
          : prev,
      );
    } catch (error) {
      console.error(error);
    } finally {
      setIsFetchingMore(false);
    }
  }, [hasNext, isFetchingMore, isLoading, nextCursor, req]);

  const markUnsaved = useCallback((id: number) => {
    setPage((prev) => ({
      ...prev,
      items: prev.items.map((item) =>
        item.id === id
          ? { ...item, isSaved: false, memberSaveType: "UNSAVED" }
          : item,
      ),
    }));
  }, []);

  const sentinelRef = useReachEnd(fetchMore);
  return {
    jds: page.items,
    isLoading,
    hasFailed,
    isFetchingMore,
    hasNext,
    sentinelRef,
    markUnsaved,
  };
};
