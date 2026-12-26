import { useMemo, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { TbMessageCircle } from "react-icons/tb";
import { JobSummaryCard } from "../components/JobSummaryCard";
import { JobSummarySearch } from "../components/JobSummarySearch";
import { MyJobsBoard } from "../components/jobs/MyJobsBoard";
import { RagChatModal } from "../components/rag/RagChatModal";
import { useJobSearch } from "../hooks/useJobSearch";
import type { JobSummarySearchReq } from "../types/jobSummary";
import { parseSearchParams, toSearchParams } from "../utils/jobSearchFilter";

const JobSummaryListPage = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const [isRagModalOpen, setIsRagModalOpen] = useState(false);

  // 주소의 내용이 같으면 같은 객체. 객체가 바뀔 때마다 목록을 처음부터 다시 읽기 때문
  const queryKey = JSON.stringify(parseSearchParams(searchParams));
  const req = useMemo(
    () => JSON.parse(queryKey) as JobSummarySearchReq,
    [queryKey],
  );
  const { jds, isLoading, isFetchingMore, hasNext, sentinelRef, markUnsaved } =
    useJobSearch(req);

  return (
    <div className="relative min-h-screen bg-[#F6F8FA] pb-20">
      <button
        type="button"
        onClick={() => setIsRagModalOpen(true)}
        className="fixed bottom-8 right-8 z-50 inline-flex items-center gap-2 rounded-full bg-[#4CDFD5] px-5 py-3 text-sm font-bold text-[#083a37] shadow-lg transition hover:brightness-95"
      >
        <TbMessageCircle size={18} />
        {"\uCC44\uC6A9 \uB3C4\uC6B0\uBBF8"}
      </button>

      <MyJobsBoard onUnsaved={markUnsaved} />

      <div className="px-6 pb-10 pt-32">
        <div className="mx-auto max-w-7xl">
          <JobSummarySearch
            onSearch={(params) => setSearchParams(toSearchParams(params))}
            initialParams={req}
          />
        </div>
      </div>

      <div className="mx-auto max-w-7xl px-4 sm:px-6">
        {isLoading ? (
          <div className="py-20 text-center">Loading...</div>
        ) : jds.length > 0 ? (
          <div className="grid grid-cols-2 gap-3 md:gap-6 lg:grid-cols-3">
            {jds.map((jd) => (
              <JobSummaryCard key={jd.id} summary={jd} />
            ))}
          </div>
        ) : (
          <div className="rounded-2xl border border-dashed border-gray-200 bg-white py-32 text-center">
            검색 결과가 없습니다.
          </div>
        )}

        {/* 무한스크롤 센티넬 */}
        <div ref={sentinelRef} className="h-10" />

        {isFetchingMore && (
          <div className="py-6 text-center text-sm text-gray-400">
            불러오는 중...
          </div>
        )}

        {!hasNext && !isLoading && jds.length > 0 && (
          <div className="py-6 text-center text-sm text-gray-300">
            모든 공고를 불러왔습니다.
          </div>
        )}
      </div>

      <RagChatModal
        isOpen={isRagModalOpen}
        onClose={() => setIsRagModalOpen(false)}
      />
    </div>
  );
};

export default JobSummaryListPage;
