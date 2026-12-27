import { useCallback, useEffect, useRef } from "react";
import { useSearchParams } from "react-router-dom";
import { jobCardService } from "../services/jobCardService";
import { useAuthStore } from "../store/authStore";
import type { JobEvent } from "../types/jobCard";

const SHOWN_MS = 1_000;
const SHOWN_RATIO = 0.5;
const FLUSH_MS = 5_000;
// API 가 한 번에 받는 수
const MAX_BATCH = 100;
const MIDDLE_BUTTON = 1;

type ShownContext = Pick<JobEvent, "screen" | "sortBy" | "filtered">;

/** 상세를 연 자리 */
export type OpenedFrom = Pick<
  JobEvent,
  "screen" | "position" | "sortBy" | "filtered"
>;

/** 추천 학습 재료. 보내지 못해도 화면에는 알리지 않고 버림 */
const send = async (events: JobEvent[]) => {
  try {
    await jobCardService.sendEvents(events);
  } catch (error) {
    console.error("Failed to send job events", error);
  }
};

/** 기록 하나를 바로 보냄 */
export const recordJobEvent = (event: JobEvent) => {
  if (useAuthStore.getState().isAuthenticated) void send([event]);
};

/** 상세로 가는 링크의 속성. 새 탭으로 열어도 순서와 정렬이 남게 누를 때 기록 */
export const openingLink = (jobSummaryId: number, from: OpenedFrom) => {
  const record = () =>
    recordJobEvent({ jobSummaryId, kind: "OPENED", ...from });
  return {
    to: `/jd/${jobSummaryId}?from=${from.screen}`,
    onClick: record,
    onAuxClick: ({ button }: { button: number }) => {
      if (button === MIDDLE_BUTTON) record();
    },
  };
};

/** 주소로 바로 연 상세만 기록. from 이 있으면 링크를 누를 때 이미 남김 */
export const useOpenedEvent = (jobSummaryId: number) => {
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const [params] = useSearchParams();
  const isRecorded = params.has("from");
  const recorded = useRef<number | null>(null);

  useEffect(() => {
    if (!isAuthenticated || isRecorded || !jobSummaryId) return;
    if (recorded.current === jobSummaryId) return;
    recorded.current = jobSummaryId;
    recordJobEvent({ jobSummaryId, kind: "OPENED", screen: "DIRECT" });
  }, [isAuthenticated, isRecorded, jobSummaryId]);
};

/** 절반 넘게 1초 이상 보인 카드를 한 번씩 알려 주는 감시자 */
const createShownObserver = (
  onShown: (jobSummaryId: number, position: number) => void,
) => {
  const timers = new Map<Element, number>();
  const seen = new Set<number>();
  const observer = new IntersectionObserver(
    (entries) =>
      entries.forEach(({ target, isIntersecting }) => {
        window.clearTimeout(timers.get(target));
        const { jobId, position } = (target as HTMLElement).dataset;
        const id = Number(jobId);
        if (!isIntersecting || seen.has(id)) return;
        const timer = window.setTimeout(() => {
          seen.add(id);
          onShown(id, Number(position));
        }, SHOWN_MS);
        timers.set(target, timer);
      }),
    { threshold: SHOWN_RATIO },
  );
  const stop = () => {
    timers.forEach((timer) => window.clearTimeout(timer));
    observer.disconnect();
  };
  return { observer, stop };
};

/**
 * 목록에서 보인 카드를 모아서 보냄
 *
 * @returns 카드를 감싼 요소의 ref. data-job-id 와 data-position 이 있어야 함
 */
export const useShownEvents = ({ screen, sortBy, filtered }: ShownContext) => {
  const cards = useRef(new Set<Element>());
  const observerRef = useRef<IntersectionObserver | null>(null);
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);

  useEffect(() => {
    if (!isAuthenticated) return;
    const queue: JobEvent[] = [];
    const flush = () => {
      while (queue.length > 0) void send(queue.splice(0, MAX_BATCH));
    };
    const { observer, stop } = createShownObserver((jobSummaryId, position) =>
      queue.push({
        jobSummaryId,
        kind: "SHOWN",
        screen,
        position,
        sortBy,
        filtered,
      }),
    );
    observerRef.current = observer;
    cards.current.forEach((card) => observer.observe(card));
    const interval = window.setInterval(flush, FLUSH_MS);
    window.addEventListener("pagehide", flush);
    return () => {
      window.clearInterval(interval);
      window.removeEventListener("pagehide", flush);
      stop();
      observerRef.current = null;
      flush();
    };
  }, [isAuthenticated, screen, sortBy, filtered]);

  return useCallback((card: HTMLElement | null) => {
    if (!card) return;
    const watched = cards.current;
    watched.add(card);
    observerRef.current?.observe(card);
    return () => {
      watched.delete(card);
      observerRef.current?.unobserve(card);
    };
  }, []);
};
