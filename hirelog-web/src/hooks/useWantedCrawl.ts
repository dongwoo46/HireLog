import { useCallback, useEffect, useState } from 'react';
import { toast } from 'react-toastify';
import { adminService } from '../services/adminService';
import type { AdminCrawlStartResult, AdminCrawlStatus } from '../types/admin';

const POLL_INTERVAL_MS = 5000;

export function formatRetryAfter(seconds: number): string {
    const minutes = Math.floor(seconds / 60);
    const rest = seconds % 60;
    return minutes > 0 ? `${minutes}분 ${rest}초` : `${rest}초`;
}

function notifyStartResult(result: AdminCrawlStartResult) {
    if (result.outcome === 'STARTED') {
        toast.success('원티드 수집을 시작했습니다.');
    } else if (result.outcome === 'ALREADY_RUNNING') {
        toast.info('이미 수집이 실행 중입니다.');
    } else {
        toast.info(`마지막 수집이 끝난 지 얼마 안 됐습니다. ${formatRetryAfter(result.retryAfterSeconds)} 뒤에 다시 시도하세요.`);
    }
}

export function useWantedCrawl() {
    const [status, setStatus] = useState<AdminCrawlStatus | null>(null);
    const [hasLoadFailed, setHasLoadFailed] = useState(false);
    const [isStarting, setIsStarting] = useState(false);

    const refresh = useCallback(async () => {
        try {
            setStatus(await adminService.getWantedCrawlStatus());
            setHasLoadFailed(false);
        } catch (error) {
            console.error('Failed to fetch crawl status', error);
            setHasLoadFailed(true);
        }
    }, []);

    useEffect(() => {
        refresh();
    }, [refresh]);

    // 수집 중이거나 최소 간격이 남아 있는 동안만 상태를 다시 읽는다
    const needsPolling = status !== null && (status.state === 'RUNNING' || status.retryAfterSeconds > 0);
    useEffect(() => {
        if (!needsPolling) return;
        const timer = setInterval(refresh, POLL_INTERVAL_MS);
        return () => clearInterval(timer);
    }, [needsPolling, refresh]);

    const start = useCallback(async () => {
        setIsStarting(true);
        try {
            notifyStartResult(await adminService.startWantedCrawl());
            await refresh();
        } catch (error) {
            console.error('Failed to start crawl', error);
            toast.error('수집 시작에 실패했습니다.');
        } finally {
            setIsStarting(false);
        }
    }, [refresh]);

    return { status, hasLoadFailed, isStarting, start, refresh };
}
