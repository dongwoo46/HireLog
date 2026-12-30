import { useIncidents } from "../../hooks/useIncidents";
import type {
  AdminCrawlRun,
  AdminIncident,
  AdminIncidentOverview,
  IncidentStatus,
} from "../../types/admin";
import { Pagination } from "../common/Pagination";
import { AdminCrawlCandidateList } from "./AdminCrawlCandidateList";

const TYPE_LABELS: Record<string, string> = {
  BLOCKED: "원티드 차단",
  RUN_ERROR: "수집 중단",
  RUN_INTERRUPTED: "수집 멈춤",
  CRAWL_NOT_STARTED: "수집 안 됨",
  LIST_EMPTY: "빈 목록",
  LIST_INCOMPLETE: "목록 덜 읽음",
  CARD_UNREADABLE: "목록 읽기 실패",
  DETAIL_FAILED: "상세 읽기 실패",
  DETAIL_GONE: "상세 페이지 없음",
  SCHEMA_CHANGED: "원티드 구조 변경",
  DETAIL_FIELD_EMPTY: "빈 항목",
  COMPANY_FAILED: "회사 정보 읽기 실패",
  COMPANY_GONE: "회사 페이지 없음",
  COMPANY_SCHEMA_CHANGED: "회사 정보 구조 변경",
  NPS_FAILED: "국민연금 조회 실패",
  NPS_SCHEMA_CHANGED: "국민연금 구조 변경",
  NPS_MATCH_LOW: "국민연금 회사 확인 안 됨",
  FSC_FAILED: "금융위 조회 실패",
  FSC_SCHEMA_CHANGED: "금융위 구조 변경",
  FSC_MATCH_LOW: "금융위 회사 확인 안 됨",
  DART_FAILED: "전자공시 조회 실패",
  DART_SCHEMA_CHANGED: "전자공시 구조 변경",
  DART_MATCH_LOW: "전자공시 회사 확인 안 됨",
  VENTURE_FAILED: "벤처기업명단 조회 실패",
  VENTURE_SCHEMA_CHANGED: "벤처기업명단 구조 변경",
  VENTURE_MATCH_LOW: "벤처기업명단 회사 확인 안 됨",
  RECHECK_FAILED: "공고 재확인 실패",
  POSTING_STATUS_UNKNOWN: "모르는 모집 상태",
  POSTING_STORE_FAILED: "공고 저장 실패",
  POSTING_UPDATE_FAILED: "공고 갱신 실패",
  SEARCH_INDEX_INIT_FAILED: "검색 색인 준비 실패",
  RECOMMEND_FEATURE_FAILED: "추천 재료 계산 실패",
  RECOMMEND_REQUEST_DELAYED: "«지금 계산» 처리 안 됨",
  CAREER_SYNC_STALLED: "커리어 동기화 멈춤",
  VECTOR_FAILED: "공고 벡터 계산 실패",
  VECTOR_CRASHED: "공고 벡터 계산 강제 종료",
  MEMORY_LOW: "서버 메모리 부족",
};

const RUN_LABELS: Record<
  NonNullable<AdminIncidentOverview["lastRun"]>["status"],
  string
> = {
  RUNNING: "수집 중",
  SUCCEEDED: "성공",
  FAILED: "실패",
  BLOCKED: "원티드가 접근을 차단함",
};

const FILTERS: { label: string; value: IncidentStatus | undefined }[] = [
  { label: "해결 안 됨", value: "OPEN" },
  { label: "해결됨", value: "RESOLVED" },
  { label: "전체", value: undefined },
];

function formatTime(value: string | null | undefined): string {
  return value ? new Date(value).toLocaleString("ko-KR") : "-";
}

function Overview({ overview }: { overview: AdminIncidentOverview }) {
  const { lastRun } = overview;
  return (
    <dl className="grid grid-cols-[8rem_1fr] gap-y-3 rounded-xl border border-gray-100 p-6 text-sm">
      <dt className="text-gray-400">해결 안 된 장애</dt>
      <dd
        className={
          overview.openCount > 0
            ? "font-semibold text-red-500"
            : "text-gray-900"
        }
      >
        {overview.openCount}건
      </dd>
      <dt className="text-gray-400">마지막 정상 수집</dt>
      <dd className="text-gray-900">{formatTime(overview.lastSucceededAt)}</dd>
      <dt className="text-gray-400">마지막 수집</dt>
      <dd className="text-gray-900">
        {lastRun
          ? `${formatTime(lastRun.startedAt)} (${RUN_LABELS[lastRun.status]})`
          : "기록 없음"}
      </dd>
    </dl>
  );
}

const RUN_COLORS: Record<AdminCrawlRun["status"], string> = {
  RUNNING: "text-gray-500",
  SUCCEEDED: "text-green-600",
  FAILED: "text-red-500",
  BLOCKED: "text-red-500",
};

function RunTable({ runs }: { runs: AdminCrawlRun[] }) {
  return (
    <div className="overflow-x-auto rounded-xl border border-gray-100">
      <table className="w-full whitespace-nowrap text-sm">
        <thead className="bg-gray-50 text-left text-xs text-gray-400">
          <tr>
            <th className="px-4 py-2">시작 시각</th>
            <th className="px-4 py-2">결과</th>
            <th className="px-4 py-2">저장</th>
            <th className="px-4 py-2">조건 제외</th>
            <th className="px-4 py-2">읽기 실패</th>
          </tr>
        </thead>
        <tbody>
          {runs.map((run) => (
            <tr key={run.startedAt} className="border-t border-gray-100">
              <td className="px-4 py-2 text-gray-900">
                {formatTime(run.startedAt)}
              </td>
              <td
                className={`px-4 py-2 font-semibold ${RUN_COLORS[run.status]}`}
              >
                {RUN_LABELS[run.status]}
              </td>
              <td className="px-4 py-2">{run.metrics.details?.saved ?? "-"}</td>
              <td className="px-4 py-2">
                {run.metrics.details?.excluded ?? "-"}
              </td>
              <td className="px-4 py-2">
                {run.metrics.details?.failed ?? "-"}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function IncidentCard({
  incident,
  onResolve,
}: {
  incident: AdminIncident;
  onResolve: (id: number) => void;
}) {
  const isOpen = incident.status === "OPEN";
  return (
    <li className="space-y-3 rounded-xl border border-gray-100 p-5">
      <div className="flex items-start justify-between gap-4">
        <div>
          <p className="text-sm font-semibold text-gray-900">
            <span
              className={`mr-2 inline-block h-2 w-2 rounded-full ${isOpen ? "bg-red-400" : "bg-green-400"}`}
            />
            {TYPE_LABELS[incident.type] ?? incident.type}
          </p>
          <p className="mt-1 break-words text-sm text-gray-600">
            {incident.message}
          </p>
        </div>
        {isOpen && (
          <button
            onClick={() => onResolve(incident.id)}
            className="shrink-0 rounded-lg border border-gray-200 px-3 py-1.5 text-xs font-semibold text-gray-600 hover:bg-gray-50"
          >
            해결됨으로 바꾸기
          </button>
        )}
      </div>
      <p className="text-xs text-gray-400">
        처음 {formatTime(incident.firstOccurredAt)} · 마지막{" "}
        {formatTime(incident.lastOccurredAt)} · {incident.occurrenceCount}회
        {incident.resolvedAt &&
          ` · ${incident.resolution === "AUTO" ? "자동" : "직접"} 해결 ${formatTime(incident.resolvedAt)}`}
      </p>
      {Object.keys(incident.detail).length > 0 && (
        <details className="text-xs text-gray-500">
          <summary className="cursor-pointer">자세히</summary>
          <pre className="mt-2 overflow-x-auto rounded-lg bg-gray-50 p-3">
            {JSON.stringify(incident.detail, null, 2)}
          </pre>
        </details>
      )}
    </li>
  );
}

function StatusFilter({
  status,
  onChange,
}: {
  status: IncidentStatus | undefined;
  onChange: (status: IncidentStatus | undefined) => void;
}) {
  return (
    <div className="flex gap-2">
      {FILTERS.map((filter) => (
        <button
          key={filter.label}
          onClick={() => onChange(filter.value)}
          className={`rounded-lg px-3 py-1.5 text-sm font-medium ${
            status === filter.value
              ? "bg-[#3FB6B2] text-white"
              : "bg-gray-100 text-gray-600 hover:bg-gray-200"
          }`}
        >
          {filter.label}
        </button>
      ))}
    </div>
  );
}

export default function AdminIncidentTab() {
  const {
    status,
    changeStatus,
    page,
    setPage,
    overview,
    incidents,
    runs,
    runPage,
    setRunPage,
    hasLoadFailed,
    refresh,
    resolve,
  } = useIncidents();

  return (
    <div className="space-y-6">
      <h2 className="text-xl font-bold text-gray-900">수집 기록·장애</h2>

      {hasLoadFailed && (
        <div className="flex items-center gap-3 text-sm text-red-500">
          장애 기록을 불러오지 못했습니다.
          <button
            onClick={refresh}
            className="rounded-lg px-3 py-1 text-gray-600 hover:bg-gray-100"
          >
            다시 불러오기
          </button>
        </div>
      )}
      {overview && <Overview overview={overview} />}

      {runs && (
        <section className="space-y-3">
          <h3 className="text-sm font-bold text-gray-900">수집 실행 기록</h3>
          <RunTable runs={runs.items} />
          <Pagination
            currentPage={runPage}
            totalPages={runs.totalPages}
            onPageChange={setRunPage}
          />
        </section>
      )}

      <AdminCrawlCandidateList />

      <h3 className="text-sm font-bold text-gray-900">장애</h3>
      <StatusFilter status={status} onChange={changeStatus} />

      {!incidents && !hasLoadFailed && (
        <div className="h-24 animate-pulse rounded-xl bg-gray-50" />
      )}
      {incidents?.items.length === 0 && (
        <p className="rounded-xl border border-dashed border-gray-200 py-12 text-center text-sm text-gray-400">
          장애가 없습니다.
        </p>
      )}
      <ul className="space-y-3">
        {incidents?.items.map((incident) => (
          <IncidentCard
            key={incident.id}
            incident={incident}
            onResolve={resolve}
          />
        ))}
      </ul>
      <Pagination
        currentPage={page}
        totalPages={incidents?.totalPages ?? 0}
        onPageChange={setPage}
      />
    </div>
  );
}
