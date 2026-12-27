import type { Recommendation } from "../../types/recommendation";
import {
  lacksInfo,
  LEVEL_LABELS,
  mainReasons,
  readinessLabel,
} from "../../utils/recommendation";

interface Props {
  recommendation: Recommendation;
}

const LEVEL_STYLES = {
  STRONG: "bg-[#1f7f7b] text-white",
  RECOMMENDED: "bg-[#3FB6B2]/15 text-[#1f7f7b]",
} as const;

export const RecommendLevelBadge = ({ recommendation }: Props) =>
  recommendation.level ? (
    <span
      className={`shrink-0 rounded-md px-2 py-0.5 text-xs font-bold ${LEVEL_STYLES[recommendation.level]}`}
    >
      {LEVEL_LABELS[recommendation.level]}
    </span>
  ) : null;

/** 카드에 보이는 추천 단계와 이유. 나에게만 보임 */
export const RecommendationReasons = ({ recommendation }: Props) => {
  const readiness = readinessLabel(recommendation.readiness);
  return (
    <div className="space-y-1.5 rounded-lg border border-[#3FB6B2]/30 px-3 py-2 text-xs">
      <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
        <RecommendLevelBadge recommendation={recommendation} />
        {lacksInfo(recommendation) && (
          <span className="text-gray-500">정보 부족</span>
        )}
        {readiness && (
          <span className="font-semibold text-gray-700">{readiness}</span>
        )}
      </div>
      <dl className="space-y-1">
        {mainReasons(recommendation).map(
          ({ category, label, text, isRaised }) => (
            <div key={category} className="flex gap-2">
              <dt className="w-[5.5rem] shrink-0 text-gray-500">{label}</dt>
              <dd
                className={`min-w-0 font-semibold ${isRaised ? "text-[#1f7f7b]" : "text-rose-700"}`}
              >
                {text}
              </dd>
            </div>
          ),
        )}
      </dl>
    </div>
  );
};
