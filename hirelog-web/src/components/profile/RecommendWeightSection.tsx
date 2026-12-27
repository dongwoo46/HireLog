import { useState } from "react";
import { useRecommendWeights } from "../../hooks/useRecommendWeights";
import type { RecommendWeightsRes } from "../../services/recommendationService";
import {
  RECOMMEND_CATEGORIES,
  type RecommendCategory,
  type RecommendWeights,
} from "../../types/recommendation";
import {
  accuracyLabel,
  CATEGORY_LABELS,
  learnedPercent,
  learningLabel,
  totalOf,
} from "../../utils/recommendation";

const MAX_WEIGHT = 50;
const PERCENT = 100;

interface RowProps {
  category: RecommendCategory;
  value: number;
  total: number;
  /** 별점에서 배워 실제로 쓰는 비중(%). 정한 것과 비슷하면 null */
  learned: number | null;
  onChange: (value: number) => void;
}

const WeightRow = ({ category, value, total, learned, onChange }: RowProps) => (
  <label className="grid grid-cols-[6.5rem_minmax(0,1fr)_2.75rem] items-center gap-3 text-sm sm:grid-cols-[8rem_minmax(0,1fr)_3rem]">
    <span className="font-semibold text-gray-900">
      {CATEGORY_LABELS[category]}
    </span>
    <input
      type="range"
      min={0}
      max={Math.max(MAX_WEIGHT, value)}
      value={value}
      onChange={(e) => onChange(Number(e.target.value))}
      className="h-8 w-full accent-[#3FB6B2]"
    />
    <span className="text-right tabular-nums text-gray-700">
      {total > 0 ? Math.round((value / total) * PERCENT) : 0}%
    </span>
    {learned !== null && (
      <span className="col-span-2 col-start-2 -mt-2 text-xs font-semibold text-[#1f7f7b]">
        별점을 더해 {learned}%로 써요
      </span>
    )}
  </label>
);

interface FormProps {
  saved: RecommendWeightsRes;
  isSaving: boolean;
  onSave: (weights: RecommendWeights) => void;
}

const WeightForm = ({ saved, isSaving, onSave }: FormProps) => {
  const [weights, setWeights] = useState(saved.weights);
  const total = totalOf(weights);
  return (
    <>
      <div className="space-y-2">
        {RECOMMEND_CATEGORIES.map((category) => (
          <WeightRow
            key={category}
            category={category}
            value={weights[category]}
            total={total}
            learned={learnedPercent(category, saved.weights, saved.learning)}
            onChange={(value) => setWeights({ ...weights, [category]: value })}
          />
        ))}
      </div>
      {total === 0 && (
        <p role="alert" className="text-sm text-rose-700">
          하나는 0보다 크게 두세요.
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        <button
          type="button"
          disabled={isSaving || total === 0}
          onClick={() => onSave(weights)}
          className="min-h-11 rounded-xl bg-[#4CDFD5] px-6 text-sm font-bold text-[#083a37] disabled:opacity-60"
        >
          {isSaving ? "저장하는 중" : "비중 저장"}
        </button>
        <button
          type="button"
          onClick={() => setWeights(saved.defaults)}
          className="min-h-11 rounded-xl border border-gray-200 px-5 text-sm font-bold text-gray-700"
        >
          처음 비중으로
        </button>
      </div>
    </>
  );
};

/** 추천순의 종합 점수에서 카테고리마다 차지하는 몫 */
export const RecommendWeightSection = () => {
  const { saved, hasFailed, isSaving, save } = useRecommendWeights();
  const accuracy = accuracyLabel(saved?.learning);
  return (
    <div className="space-y-5 rounded-3xl border border-[#4CDFD5]/20 bg-white p-6 shadow-sm sm:p-10">
      <div>
        <h2 className="text-lg font-bold text-gray-900">추천에서 중요한 것</h2>
        <p className="mt-1 text-sm text-gray-500">
          중요한 것일수록 크게 두세요. 저장하면 추천순과 추천 단계에 바로
          반영돼요.
        </p>
      </div>
      {saved && (
        <div className="space-y-1 rounded-xl bg-[#3FB6B2]/10 px-4 py-3 text-sm text-gray-700">
          <p>{learningLabel(saved.learning)}</p>
          {accuracy && <p className="text-xs text-gray-600">{accuracy}</p>}
        </div>
      )}
      {saved ? (
        <WeightForm saved={saved} isSaving={isSaving} onSave={save} />
      ) : (
        <p className="text-sm text-gray-500">
          {hasFailed
            ? "비중을 불러오지 못했어요. 잠시 뒤에 다시 열어 주세요."
            : "불러오는 중이에요."}
        </p>
      )}
    </div>
  );
};
