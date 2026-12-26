import { useCrawlCandidates } from '../../hooks/useCrawlCandidates';
import type { AdminCrawlCandidate, CrawlCandidateResult } from '../../types/admin';
import { Pagination } from '../common/Pagination';

const RESULTS: Record<CrawlCandidateResult, { label: string; color: string }> = {
    SAVED: { label: '저장됨', color: 'bg-green-50 text-green-700' },
    FAILED: { label: '실패', color: 'bg-red-50 text-red-600' },
    EXCLUDED: { label: '조건 제외', color: 'bg-gray-100 text-gray-600' },
    DUPLICATE: { label: '중복', color: 'bg-amber-50 text-amber-700' },
    WAITING: { label: '대기', color: 'bg-blue-50 text-blue-700' },
};

const FILTERS: { label: string; value: CrawlCandidateResult | undefined }[] = [
    { label: '전체', value: undefined },
    ...(Object.keys(RESULTS) as CrawlCandidateResult[]).map((value) => ({ label: RESULTS[value].label, value })),
];

const REASON_LABELS: Record<string, string> = {
    NOT_DEVELOPMENT: '개발과 무관한 직무',
    UNINTERESTED_JOB: '관심 없는 개발 직무',
    FRONTEND_MOBILE_ONLY: '프론트엔드·모바일 전담',
    LOCATION: '서울·경기 밖',
};

function reasonOf(candidate: AdminCrawlCandidate): string | null {
    if (candidate.result === 'EXCLUDED' && candidate.filterReason) {
        return REASON_LABELS[candidate.filterReason] ?? candidate.filterReason;
    }
    if (candidate.result === 'FAILED') {
        return `${candidate.attemptCount}번 시도 · ${candidate.lastError ?? '이유 기록 없음'}`;
    }
    return null;
}

function CandidateRow({ candidate }: { candidate: AdminCrawlCandidate }) {
    const { label, color } = RESULTS[candidate.result];
    const reason = reasonOf(candidate);
    return (
        <li className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-start sm:gap-4">
            <span className={`w-fit shrink-0 rounded-full px-2.5 py-0.5 text-xs font-semibold sm:w-20 sm:text-center ${color}`}>
                {label}
            </span>
            <div className="min-w-0 flex-1">
                <a href={candidate.url} target="_blank" rel="noopener noreferrer" className="text-sm font-semibold text-gray-900 hover:underline">
                    {candidate.positionName}
                </a>
                <p className="text-xs text-gray-500">{candidate.brandName}</p>
                {reason && <p className="mt-1 break-words text-xs text-gray-600">{reason}</p>}
            </div>
            <time className="shrink-0 text-xs text-gray-400">{new Date(candidate.updatedAt).toLocaleString('ko-KR')}</time>
        </li>
    );
}

export function AdminCrawlCandidateList() {
    const { result, changeResult, page, setPage, candidates, hasLoadFailed, refresh } = useCrawlCandidates();

    return (
        <section className="space-y-3">
            <h3 className="text-sm font-bold text-gray-900">공고별 수집 기록</h3>
            <div className="flex flex-wrap gap-2">
                {FILTERS.map((filter) => (
                    <button
                        key={filter.label}
                        onClick={() => changeResult(filter.value)}
                        className={`rounded-lg px-3 py-1.5 text-sm font-medium ${
                            result === filter.value ? 'bg-[#3FB6B2] text-white' : 'bg-gray-100 text-gray-600 hover:bg-gray-200'
                        }`}
                    >
                        {filter.label}
                    </button>
                ))}
            </div>

            {hasLoadFailed && (
                <div className="flex items-center gap-3 text-sm text-red-500">
                    공고별 기록을 불러오지 못했습니다.
                    <button onClick={() => refresh()} className="rounded-lg px-3 py-1 text-gray-600 hover:bg-gray-100">
                        다시 불러오기
                    </button>
                </div>
            )}
            {!candidates && !hasLoadFailed && <div className="h-24 animate-pulse rounded-xl bg-gray-50" />}
            {candidates?.items.length === 0 && (
                <p className="rounded-xl border border-dashed border-gray-200 py-12 text-center text-sm text-gray-400">
                    해당하는 공고가 없습니다.
                </p>
            )}
            {candidates && candidates.items.length > 0 && (
                <ul className="divide-y divide-gray-100 rounded-xl border border-gray-100">
                    {candidates.items.map((candidate) => <CandidateRow key={candidate.id} candidate={candidate} />)}
                </ul>
            )}
            <Pagination currentPage={page} totalPages={candidates?.totalPages ?? 0} onPageChange={setPage} />
        </section>
    );
}
