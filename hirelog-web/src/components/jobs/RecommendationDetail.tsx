import { useQuery } from "@tanstack/react-query";
import { recommendationService } from "../../services/recommendationService";
import { useAuthStore } from "../../store/authStore";
import type { CategoryScore } from "../../types/recommendation";
import {
  CATEGORY_LABELS,
  describeCategory,
  lacksInfo,
  readinessLabel,
} from "../../utils/recommendation";
import { RecommendLevelBadge } from "./RecommendationReasons";

const PERCENT = 100;

const CategoryRow = ({ item }: { item: CategoryScore }) => {
  const isKnown = item.score !== null && item.score !== undefined;
  const percent = Math.round((item.score ?? 0) * PERCENT);
  return (
    <li className="grid grid-cols-[6.5rem_minmax(0,1fr)] items-center gap-x-3 gap-y-1 text-sm sm:grid-cols-[7.5rem_9rem_minmax(0,1fr)]">
      <span className="font-semibold text-gray-900">
        {CATEGORY_LABELS[item.category]}
      </span>
      {isKnown ? (
        <span className="flex items-center gap-2">
          <span
            aria-hidden
            className="h-1.5 flex-1 overflow-hidden rounded-full bg-gray-100"
          >
            <span
              className="block h-full rounded-full bg-[#3FB6B2]"
              style={{ width: `${percent}%` }}
            />
          </span>
          <span className="w-8 text-right text-xs tabular-nums text-gray-600">
            {percent}
          </span>
        </span>
      ) : (
        <span className="hidden sm:block" />
      )}
      <span
        className={`col-span-2 text-[13px] sm:col-span-1 ${isKnown ? "text-gray-700" : "text-gray-500"}`}
      >
        {describeCategory(item)}
      </span>
    </li>
  );
};

/** 공고 상세의 카테고리 점수 12개. 계산하지 않았거나 로그인하지 않았으면 보이지 않음 */
export const RecommendationDetail = ({
  jobSummaryId,
}: {
  jobSummaryId: number;
}) => {
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const { data, isError } = useQuery({
    queryKey: ["recommendation", jobSummaryId],
    queryFn: () => recommendationService.getPosting(jobSummaryId),
    enabled: isAuthenticated,
    // 앞서 연 뒤 다시 계산됐을 수 있음
    refetchOnMount: "always",
  });

  if (isError) {
    return (
      <p className="rounded-3xl border border-gray-100 bg-white px-6 py-8 text-sm text-gray-500 sm:px-10">
        추천 점수를 불러오지 못했어요. 잠시 뒤에 다시 열어 주세요.
      </p>
    );
  }
  if (!data) return null;
  const readiness = readinessLabel(data.readiness);
  return (
    <section className="rounded-3xl border border-gray-100 bg-white px-6 py-8 sm:px-10">
      <div className="mx-auto max-w-3xl space-y-5">
        <div className="flex flex-wrap items-center gap-2.5">
          <h2 className="flex items-center gap-2.5 text-lg font-extrabold text-gray-900">
            <span aria-hidden className="h-5 w-1 rounded-full bg-[#3FB6B2]" />
            나에게 맞는 정도
          </h2>
          <RecommendLevelBadge recommendation={data} />
          {readiness && (
            <span className="text-sm font-semibold text-gray-700">
              {readiness}
            </span>
          )}
        </div>
        {lacksInfo(data) && (
          <p className="text-sm text-gray-600">
            회사 정보가 적어 순위가 정확하지 않을 수 있어요.
          </p>
        )}
        <ul className="space-y-3">
          {data.categories.map((item) => (
            <CategoryRow key={item.category} item={item} />
          ))}
        </ul>
        <p className="text-xs text-gray-500">
          점수는 같은 직군의 공고끼리 견준 순위를 100점으로 바꾼 값이고, 개발
          문화와 근무 방식은 공고에 적힌 만큼 매겨요. 나만 볼 수 있어요. 연봉은
          내가 받을 금액이 아니라 회사 평균이에요.
        </p>
      </div>
    </section>
  );
};
