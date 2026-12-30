import { useState } from "react";
import { useBookmark } from "../../../hooks/useBookmark";
import { useJobRating } from "../../../hooks/useJobRating";
import type { JobRating } from "../../../types/jobCard";
import type { JobSummaryDetailView } from "../../../types/jobSummary";
import { Modal } from "../../common/Modal";
import { hasSameRating, saveLabel } from "../../../utils/jobRating";
import { CompareButton } from "../comparison/CompareButton";
import { InterestLevels } from "./InterestLevels";
import { RatingForm } from "./RatingForm";
import { StarInput } from "./StarInput";

const EMPTY_RATING: JobRating = {
  total: 0,
  aspects: {},
  reasons: {},
  source: "DIRECT",
};

/** 별은 누르면 바로 저장. 나머지는 저장 단추로 */
const useDetailRating = (jd: JobSummaryDetailView) => {
  const { rating, isSaving, save } = useJobRating(jd.id, jd.rating);
  const [draft, setDraft] = useState(jd.rating ?? EMPTY_RATING);
  const change = async (next: JobRating) => {
    setDraft(next);
    if (next.total === draft.total || (await save(next))) return;
    // 별을 되돌려야 같은 별을 다시 눌러 저장할 수 있음
    setDraft((current) => ({ ...current, total: draft.total }));
  };
  const bookmark = useBookmark({
    ...jd,
    isSaved: jd.memberSaveType != null && jd.memberSaveType !== "UNSAVED",
  });
  const clear = async () => {
    if (await save(null)) setDraft(EMPTY_RATING);
  };
  return { rating, draft, isSaving, change, clear, save, bookmark };
};

type Editor = ReturnType<typeof useDetailRating>;

const RatingBody = ({
  editor: { rating, draft, isSaving, change, clear, save, bookmark },
}: {
  editor: Editor;
}) => (
  <>
    <RatingForm rating={draft} onChange={change} isSaving={isSaving}>
      <InterestLevels bookmark={bookmark} />
    </RatingForm>
    <div className="sticky bottom-0 mt-5 flex items-center justify-between bg-white py-3">
      <button
        type="button"
        disabled={isSaving || !rating}
        onClick={() => void clear()}
        className="min-h-10 text-sm text-gray-500 underline disabled:opacity-40"
      >
        평점 지우기
      </button>
      <button
        type="button"
        disabled={isSaving || draft.total === 0 || hasSameRating(draft, rating)}
        onClick={() => void save(draft)}
        className="min-h-11 rounded-xl bg-[#4CDFD5] px-6 text-sm font-bold text-[#083a37] disabled:opacity-50"
      >
        {saveLabel(isSaving, rating)}
      </button>
    </div>
  </>
);

/** 상세의 평가 칸. 1024px 부터는 옆 칸, 그보다 좁으면 아래 고정 막대 */
export const DetailRatingPanel = ({ jd }: { jd: JobSummaryDetailView }) => {
  const editor = useDetailRating(jd);
  const [isOpen, setIsOpen] = useState(false);
  return (
    <>
      <aside className="sticky top-24 hidden max-h-[calc(100dvh-7rem)] overflow-y-auto rounded-3xl border border-gray-100 bg-white p-5 lg:block">
        {/* 항목을 매기며 칸을 스크롤해도 늘 누를 수 있게 */}
        <div className="sticky -top-5 z-10 -mt-5 bg-white pb-3 pt-5">
          <CompareButton jobSummaryId={jd.id} className="w-full" />
        </div>
        <h3 className="mb-2 text-center text-base font-bold text-gray-900">
          내 평가
        </h3>
        <RatingBody editor={editor} />
      </aside>
      <div className="fixed inset-x-0 bottom-0 z-30 flex items-center justify-center gap-2 border-t border-gray-200 bg-white px-3 py-2 lg:hidden">
        <StarInput
          label="총점"
          value={editor.draft.total}
          onChange={(total) => editor.change({ ...editor.draft, total })}
          size={28}
          disabled={editor.isSaving}
        />
        <CompareButton jobSummaryId={jd.id} label="비교" />
        <button
          type="button"
          onClick={() => setIsOpen(true)}
          className="min-h-11 rounded-xl bg-[#4CDFD5] px-4 text-sm font-bold text-[#083a37]"
        >
          평가
        </button>
      </div>
      <Modal
        isOpen={isOpen}
        onClose={() => setIsOpen(false)}
        title="내 평가"
        fullOnMobile
      >
        {isOpen && <RatingBody editor={editor} />}
      </Modal>
    </>
  );
};
