import { useState } from 'react';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'react-toastify';
import { adminService } from '../services/adminService';
import type { IncidentStatus } from '../types/admin';

const QUERY_KEY = 'admin-incidents';

export function useIncidents() {
    const queryClient = useQueryClient();
    const [status, setStatus] = useState<IncidentStatus | undefined>('OPEN');
    const [page, setPage] = useState(0);

    const overview = useQuery({
        queryKey: [QUERY_KEY, 'overview'],
        queryFn: adminService.getIncidentOverview,
    });
    const incidents = useQuery({
        queryKey: [QUERY_KEY, 'list', status, page],
        queryFn: () => adminService.getIncidents(page, status),
        placeholderData: keepPreviousData,
    });

    const [runPage, setRunPage] = useState(0);
    const runs = useQuery({
        queryKey: [QUERY_KEY, 'runs', runPage],
        queryFn: () => adminService.getCrawlRuns(runPage),
        placeholderData: keepPreviousData,
    });

    const refresh = () => queryClient.invalidateQueries({ queryKey: [QUERY_KEY] });

    const changeStatus = (next: IncidentStatus | undefined) => {
        setStatus(next);
        setPage(0);
    };

    const resolve = useMutation({
        mutationFn: adminService.resolveIncident,
        onSuccess: () => {
            toast.success('해결됨으로 바꿨습니다.');
            // 마지막 한 건을 해결하면 지금 쪽이 비므로 앞 쪽으로 이동
            if (status === 'OPEN' && page > 0 && incidents.data?.items.length === 1) setPage(page - 1);
            return refresh();
        },
        onError: () => toast.error('해결 처리에 실패했습니다.'),
    });

    return {
        status,
        changeStatus,
        page,
        setPage,
        overview: overview.data,
        incidents: incidents.data,
        runs: runs.data,
        runPage,
        setRunPage,
        hasLoadFailed: overview.isError || incidents.isError || runs.isError,
        refresh,
        resolve: resolve.mutate,
    };
}
