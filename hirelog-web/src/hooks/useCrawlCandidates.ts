import { useState } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { adminService } from '../services/adminService';
import type { CrawlCandidateResult } from '../types/admin';

export function useCrawlCandidates() {
    const [result, setResult] = useState<CrawlCandidateResult | undefined>();
    const [page, setPage] = useState(0);
    const candidates = useQuery({
        queryKey: ['admin-crawl-candidates', result, page],
        queryFn: () => adminService.getCrawlCandidates(page, result),
        placeholderData: keepPreviousData,
    });

    const changeResult = (next: CrawlCandidateResult | undefined) => {
        setResult(next);
        setPage(0);
    };

    return {
        result, changeResult, page, setPage,
        candidates: candidates.data, hasLoadFailed: candidates.isError, refresh: candidates.refetch,
    };
}
