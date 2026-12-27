import { Link } from "react-router-dom";
import { RatingStep } from "../components/jobs/rating/RatingStep";
import { useRatingQueue } from "../hooks/useRatingQueue";
import type { RatingQueueView } from "../types/jobSummary";

const Progress = ({ queue }: { queue: RatingQueueView }) => (
  <div className="mb-5">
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
    <div className="min-h-screen bg-[#F6F8FA] px-4 pb-40 pt-24 sm:px-6 lg:h-dvh lg:min-h-0 lg:pb-5">
      <div className="mx-auto max-w-6xl lg:flex lg:h-full lg:flex-col">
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
