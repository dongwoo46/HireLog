import { TbCloudDownload } from 'react-icons/tb';
import { formatRetryAfter, useWantedCrawl } from '../../hooks/useWantedCrawl';
import type { AdminCrawlRunState } from '../../types/admin';

const STATE_LABELS: Record<AdminCrawlRunState, string> = {
    IDLE: '실행 기록 없음',
    RUNNING: '수집 중',
    SUCCEEDED: '성공',
    BLOCKED: '원티드가 접근을 차단함',
    CONFIG_ERROR: '설정 오류',
    FAILED: '실패',
};

const STATE_DOT_COLORS: Record<AdminCrawlRunState, string> = {
    IDLE: 'bg-gray-300',
    RUNNING: 'bg-blue-400 animate-pulse',
    SUCCEEDED: 'bg-green-400',
    BLOCKED: 'bg-orange-400',
    CONFIG_ERROR: 'bg-red-400',
    FAILED: 'bg-red-400',
};

function formatMillis(millis: number | null): string {
    return millis === null ? '-' : new Date(millis).toLocaleString('ko-KR');
}

export default function AdminCrawlTab() {
    const { status, hasLoadFailed, isStarting, start, refresh } = useWantedCrawl();

    const isRunning = status?.state === 'RUNNING';
    const cooldownSeconds = status?.retryAfterSeconds ?? 0;
    const canStart = status !== null && !isRunning && cooldownSeconds === 0 && !isStarting;

    return (
        <div className="space-y-6">
            <div className="flex justify-between items-center mb-6">
                <h2 className="text-xl font-bold text-gray-900">공고 수집</h2>
            </div>

            <div className="rounded-xl border border-gray-100 p-6 space-y-4">
                <div>
                    <p className="font-semibold text-gray-900">원티드 개발·기획·AX 공고</p>
                    <p className="mt-1 text-sm text-gray-500">
                        한 번에 공고 본문을 최대 25건 읽고, 조건에 맞는 공고를 저장합니다. 매일 08:00부터 20:00까지 2시간마다 자동으로도 수집합니다.
                    </p>
                </div>

                <button
                    onClick={start}
                    disabled={!canStart}
                    className="inline-flex items-center gap-2 rounded-xl bg-[#3FB6B2] px-4 py-2.5 text-sm font-medium text-white transition-all hover:opacity-90 disabled:cursor-not-allowed disabled:bg-gray-200 disabled:text-gray-400"
                >
                    <TbCloudDownload size={18} />
                    {isRunning ? '수집 중...' : '지금 수집하기'}
                </button>
                {!isRunning && cooldownSeconds > 0 && (
                    <p className="text-sm text-gray-500">{formatRetryAfter(cooldownSeconds)} 뒤에 다시 수집할 수 있습니다.</p>
                )}
            </div>

            <div className="rounded-xl border border-gray-100 p-6">
                <p className="mb-4 text-sm font-semibold text-gray-400">마지막 실행</p>
                {hasLoadFailed && (
                    <div className="flex items-center gap-3 text-sm text-red-500">
                        수집 상태를 불러오지 못했습니다.
                        <button onClick={refresh} className="rounded-lg px-3 py-1 text-gray-600 hover:bg-gray-100">
                            다시 불러오기
                        </button>
                    </div>
                )}
                {!hasLoadFailed && status === null && <div className="h-16 animate-pulse rounded-lg bg-gray-50/50" />}
                {status !== null && (
                    <dl className="grid grid-cols-[6rem_1fr] gap-y-3 text-sm">
                        <dt className="text-gray-400">상태</dt>
                        <dd className="text-gray-900">
                            <span className={`mr-2 inline-block h-2 w-2 rounded-full ${STATE_DOT_COLORS[status.state]}`} />
                            {STATE_LABELS[status.state]}
                        </dd>
                        <dt className="text-gray-400">시작</dt>
                        <dd className="text-gray-900">{formatMillis(status.startedAtMillis)}</dd>
                        <dt className="text-gray-400">종료</dt>
                        <dd className="text-gray-900">{isRunning ? '-' : formatMillis(status.finishedAtMillis)}</dd>
                    </dl>
                )}
            </div>
        </div>
    );
}
