import { useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { useBookmark } from "../../../hooks/useBookmark";
import { useShownEvents } from "../../../hooks/useJobEvents";
import { jdSummaryService } from "../../../services/jdSummaryService";
import type { JobRating } from "../../../types/jobCard";
import type { JobSummaryView } from "../../../types/jobSummary";
import { Modal } from "../../common/Modal";
import { CompareButton } from "../comparison/CompareButton";
import { PostingDetail } from "../detail/PostingDetail";
import { PostingHeader } from "../PostingHeader";
import { InterestLevels } from "./InterestLevels";
import { RatingForm } from "./RatingForm";
import { StarInput } from "./StarInput";

const EMPTY_RATING: JobRating = {
  total: 0,
  aspects: {},
  reasons: {},
  source: "FIRST_ROUND",
};

interface Props {
  posting: JobSummaryView;
  isSaving: boolean;
  onSkip: () => void;
  onRate: (id: number, rating: JobRating) => void;
}

/** 저절로 보이는 상세라 OPENED 는 남기지 않고 제목 칸이 보인 SHOWN 만 남김 */
const PostingPane = ({ posting }: { posting: JobSummaryView }) => {
  const observe = useShownEvents({ screen: "RATING" });
  const { data, isError, refetch } = useQuery({
    queryKey: ["job-detail", posting.id],
    queryFn: () => jdSummaryService.getDetail(posting.id),
  });
  if (isError) {
    return (
      <p className="rounded-xl bg-white p-6 text-sm text-gray-500">
        공고 본문을 불러오지 못했어요.{" "}
        <button
          type="button"
          onClick={() => void refetch()}
          className="font-semibold text-[#1f7f7b] underline"
        >
          다시 시도
        </button>
      </p>
    );
  }
  if (!data) {
    return (
      <p className="p-6 text-sm text-gray-500">본문을 불러오는 중이에요.</p>
    );
  }
  return (
    <>
      <div ref={observe} data-job-id={posting.id} data-position={0}>
        <PostingHeader
          jd={data}
          canCorrectPosition={false}
          opensCompanyInNewTab
          onPositionCorrected={() => {}}
        />
      </div>
      <PostingDetail jd={data} screen="RATING" />
    </>
  );
};

interface ActionProps {
  isSaving: boolean;
  canSave: boolean;
  onSkip: () => void;
  onSave: () => void;
}

const Actions = ({ isSaving, canSave, onSkip, onSave }: ActionProps) => (
  <>
    <button
      type="button"
      disabled={isSaving}
      onClick={onSkip}
      className="min-h-11 rounded-xl border border-gray-300 px-4 text-sm font-bold text-gray-700"
    >
      건너뛰기
    </button>
    <button
      type="button"
      disabled={isSaving || !canSave}
      onClick={onSave}
      className="min-h-11 rounded-xl bg-[#4CDFD5] px-5 text-sm font-bold text-[#083a37] disabled:opacity-50"
    >
      저장하고 다음
    </button>
  </>
);

/** 한 건. 1024px 부터는 본문과 평가 칸이 따로 스크롤되고, 좁으면 아래에 고정 */
export const RatingStep = ({ posting, isSaving, onSkip, onRate }: Props) => {
  const [rating, setRating] = useState(EMPTY_RATING);
  const [isOpen, setIsOpen] = useState(false);
  const bookmark = useBookmark(posting);
  // 다음 공고로 넘어오면 맨 위에서 시작
  useEffect(() => window.scrollTo(0, 0), []);
  const actions = {
    isSaving,
    canSave: rating.total > 0,
    onSkip,
    onSave: () => onRate(posting.id, rating),
  };
  const form = (
    <RatingForm rating={rating} onChange={setRating}>
      <InterestLevels bookmark={bookmark} />
    </RatingForm>
  );
  return (
    <div className="grid gap-5 lg:min-h-0 lg:flex-1 lg:grid-cols-[minmax(0,1fr)_22rem] lg:grid-rows-[minmax(0,1fr)]">
      <div className="min-w-0 lg:overflow-y-auto">
        <PostingPane posting={posting} />
      </div>
      <aside className="hidden min-h-0 flex-col rounded-3xl border border-gray-200 bg-white lg:flex">
        <div className="flex-1 overflow-y-auto p-5">
          <CompareButton jobSummaryId={posting.id} className="mb-5 w-full" />
          {form}
        </div>
        <div className="flex justify-between border-t border-gray-100 p-3">
          <Actions {...actions} />
        </div>
      </aside>
      <div className="fixed inset-x-0 bottom-0 z-30 flex flex-col items-center gap-1.5 border-t border-gray-200 bg-white px-3 py-2 lg:hidden">
        <StarInput
          label="총점"
          value={rating.total}
          onChange={(total) => setRating({ ...rating, total })}
          size={30}
        />
        <div className="flex flex-wrap justify-center gap-1.5">
          <CompareButton jobSummaryId={posting.id} label="비교" />
          <button
            type="button"
            onClick={() => setIsOpen(true)}
            className="min-h-11 rounded-xl border border-gray-300 px-4 text-sm font-bold text-gray-700"
          >
            항목별
          </button>
          <Actions {...actions} />
        </div>
      </div>
      <Modal
        isOpen={isOpen}
        onClose={() => setIsOpen(false)}
        title="내 평가"
        fullOnMobile
      >
        {isOpen && form}
      </Modal>
    </div>
  );
};
