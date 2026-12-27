import { useState } from "react";
import { Link } from "react-router-dom";
import { JobSummaryCard } from "../components/JobSummaryCard";
import { RatingForm } from "../components/jobs/rating/RatingForm";
import { useShownEvents } from "../hooks/useJobEvents";
import { useRatingQueue } from "../hooks/useRatingQueue";
import type { JobRating } from "../types/jobCard";
import type { JobSummaryView, RatingQueueView } from "../types/jobSummary";
import { openingPath } from "../utils/jobOpening";

const EMPTY_RATING: JobRating = {
  total: 0,
  aspects: {},
  reasons: {},
  source: "FIRST_ROUND",
};

interface StepProps {
  posting: JobSummaryView;
  isSaving: boolean;
  onSkip: () => void;
  onRate: (id: number, rating: JobRating) => void;
}

const RatingStep = ({ posting, isSaving, onSkip, onRate }: StepProps) => {
  const [rating, setRating] = useState(EMPTY_RATING);
  const observe = useShownEvents({ screen: "RATING" });
  return (
    <div className="grid items-start gap-5 lg:grid-cols-2">
      <div className="min-w-0">
        <div ref={observe} data-job-id={posting.id} data-position={0}>
          <JobSummaryCard
            summary={posting}
            openedFrom={{ screen: "RATING" }}
            canRate={false}
          />
        </div>
        <Link
          to={openingPath(posting.id, { screen: "RATING" })}
          target="_blank"
          className="mt-3 inline-block text-sm font-semibold text-[#1f7f7b] underline"
        >
          새 창에서 전체 내용 보기
        </Link>
      </div>
      <div className="min-w-0 rounded-xl border border-gray-200 bg-white p-5">
        <RatingForm rating={rating} onChange={setRating} />
        <div className="sticky bottom-0 mt-5 flex justify-between bg-white py-3">
          <button
            type="button"
            disabled={isSaving}
            onClick={onSkip}
            className="min-h-11 rounded-xl border border-gray-300 px-5 text-sm font-bold text-gray-700"
          >
            건너뛰기
          </button>
          <button
            type="button"
            disabled={isSaving || rating.total === 0}
            onClick={() => onRate(posting.id, rating)}
            className="min-h-11 rounded-xl bg-[#4CDFD5] px-6 text-sm font-bold text-[#083a37] disabled:opacity-50"
          >
            저장하고 다음
          </button>
        </div>
      </div>
    </div>
  );
};

const Progress = ({ queue }: { queue: RatingQueueView }) => (
  <div className="mb-6">
    <div className="flex items-end justify-between">
      <h1 className="text-xl font-bold text-gray-900">이어서 평가하기</h1>
      <span className="text-sm font-semibold text-gray-600">
        {queue.rated} / {queue.target}
      </span>
    </div>
    <progress
      aria-label="평가한 공고"
      value={queue.rated}
      max={queue.target}
      className="mt-3 h-1.5 w-full overflow-hidden rounded-full [&::-moz-progress-bar]:bg-[#3FB6B2] [&::-webkit-progress-bar]:bg-gray-200 [&::-webkit-progress-value]:bg-[#3FB6B2]"
    />
    <p className="mt-2 text-sm text-gray-500">
      별점만 매겨도 돼요. 멈춰도 다음에 이어서 할 수 있어요.
    </p>
  </div>
);

const Done = ({ queue }: { queue: RatingQueueView }) => (
  <div className="rounded-xl border border-gray-200 bg-white px-5 py-16 text-center">
    <p className="font-bold text-gray-900">
      {queue.rated >= queue.target
        ? "처음 평가를 마쳤어요."
        : "지금은 평가할 공고가 없어요."}
    </p>
    <Link
      to="/jd"
      className="mt-3 inline-block text-sm font-semibold text-[#1f7f7b] underline"
    >
      공고 목록으로
    </Link>
  </div>
);

const JobRatingPage = () => {
  const { queue, hasFailed, isSaving, skip, rate } = useRatingQueue();
  const posting = queue?.items[0];
  return (
    <div className="min-h-screen bg-[#F6F8FA] px-4 pb-20 pt-24 sm:px-6">
      <div className="mx-auto max-w-5xl">
        {hasFailed && (
          <p className="py-24 text-center text-sm text-gray-500">
            공고를 불러오지 못했어요. 잠시 뒤에 다시 열어 주세요.
          </p>
        )}
        {!queue && !hasFailed && (
          <p className="py-24 text-center text-sm text-gray-500">
            공고를 고르는 중이에요.
          </p>
        )}
        {queue && <Progress queue={queue} />}
        {queue && !posting && <Done queue={queue} />}
        {posting && (
          <RatingStep
            key={posting.id}
            posting={posting}
            isSaving={isSaving}
            onSkip={skip}
            onRate={rate}
          />
        )}
      </div>
    </div>
  );
};

export default JobRatingPage;
