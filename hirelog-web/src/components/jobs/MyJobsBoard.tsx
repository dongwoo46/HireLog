import { useState } from "react";
import { useMyJobs, type MyJobsFilter } from "../../hooks/useMyJobs";
import { useAuthStore } from "../../store/authStore";
import { MyJobItem } from "./MyJobItem";

const MyJobsTabs = ({
  filter,
  onChange,
}: {
  filter: MyJobsFilter;
  onChange: (filter: MyJobsFilter) => void;
}) => (
  <div className="grid grid-cols-2 gap-2 rounded-xl bg-gray-100 p-1">
    <button
      onClick={() => onChange("SAVED")}
      className={`rounded-lg px-3 py-2 text-sm font-semibold transition ${
        filter === "SAVED"
          ? "bg-white text-[#3FB6B2] shadow-sm"
          : "text-gray-500"
      }`}
    >
      저장한 공고
    </button>
    <button
      onClick={() => onChange("APPLY")}
      className={`rounded-lg px-3 py-2 text-sm font-semibold transition ${
        filter === "APPLY"
          ? "bg-white text-[#3FB6B2] shadow-sm"
          : "text-gray-500"
      }`}
    >
      지원한 공고
    </button>
  </div>
);

/** 화면 오른쪽에서 여는 내 저장·지원 공고. 저장을 풀면 onUnsaved 로 목록에 알림 */
export const MyJobsBoard = ({
  onUnsaved,
}: {
  onUnsaved: (id: number) => void;
}) => {
  const { isAuthenticated } = useAuthStore();
  const [isOpen, setIsOpen] = useState(false);
  const [filter, setFilter] = useState<MyJobsFilter>("SAVED");
  const { items, loading, unsavingId, unsave } = useMyJobs(
    isOpen,
    filter,
    onUnsaved,
  );

  return (
    <>
      {isAuthenticated && !isOpen && (
        <button
          onClick={() => setIsOpen(true)}
          className="fixed bottom-24 right-0 z-50 md:bottom-auto md:top-48 rounded-l-2xl bg-[#3FB6B2] px-4 py-3 text-sm font-semibold text-white shadow-lg transition hover:bg-[#35A09D]"
        >
          내 저장/지원 공고
        </button>
      )}

      <div
        className={`fixed right-0 top-0 z-40 h-full w-full max-w-md border-l border-gray-100 bg-white shadow-2xl transition-transform duration-300 ${
          isAuthenticated && isOpen ? "translate-x-0" : "translate-x-full"
        }`}
      >
        <div className="flex h-full flex-col">
          <div className="border-b border-gray-100 px-6 pb-4 pt-24">
            <div className="mb-4 flex items-center justify-between">
              <h3 className="text-base font-bold text-gray-900">
                내 공고 보드
              </h3>
              <button
                onClick={() => setIsOpen(false)}
                className="rounded-lg px-2 py-1 text-sm text-gray-500 hover:bg-gray-100"
              >
                닫기
              </button>
            </div>

            <MyJobsTabs filter={filter} onChange={setFilter} />
          </div>

          <div className="flex-1 space-y-3 overflow-y-auto p-6">
            {loading ? (
              <div className="text-center text-sm text-gray-400">
                목록을 불러오는 중...
              </div>
            ) : items.length > 0 ? (
              items.map((jd) => (
                <MyJobItem
                  key={`${jd.id}-${jd.memberSaveType}`}
                  jd={jd}
                  isUnsaving={unsavingId === jd.id}
                  onUnsave={unsave}
                />
              ))
            ) : (
              <div className="mt-10 text-center text-sm text-gray-400">
                표시할 공고가 없습니다.
              </div>
            )}
          </div>
        </div>
      </div>
    </>
  );
};
