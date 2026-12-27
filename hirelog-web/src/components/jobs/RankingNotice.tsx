import { Link } from "react-router-dom";
import type { RankingView } from "../../types/recommendation";
import { learningNotice, rankedAtLabel } from "../../utils/recommendation";

interface Props {
  /** 추천순이 아니면 null */
  ranking: RankingView | null;
  onReload: () => void;
}

/** 추천순 목록 위의 안내. 순위가 바뀌어도 목록을 저절로 바꾸지 않음 */
export const RankingNotice = ({ ranking, onReload }: Props) => {
  if (!ranking) return null;
  if (!ranking.computedAt) {
    return (
      <p className="mb-3 rounded-xl border border-[#3FB6B2]/40 bg-[#3FB6B2]/10 px-4 py-3 text-sm text-gray-700">
        아직 추천 점수가 없어 새 공고부터 보여요. 커리어 파일을 올리면 매시
        40분에 계산해요.{" "}
        <Link to="/profile" className="font-bold text-[#1f7f7b] underline">
          커리어 파일 올리기
        </Link>
      </p>
    );
  }
  if (!ranking.isOutdated) {
    return (
      <p className="mb-3 text-xs text-gray-500">
        {rankedAtLabel(ranking.computedAt)}{" "}
        {learningNotice(ranking.ratingCount)}
      </p>
    );
  }
  return (
    <div
      role="status"
      className="sticky top-20 z-20 mb-3 flex items-center justify-between gap-3 rounded-xl border border-[#3FB6B2]/40 bg-white px-4 py-2 text-sm text-gray-700 shadow-md"
    >
      순위가 새로 계산됐어요.
      <button
        type="button"
        onClick={onReload}
        className="min-h-9 shrink-0 rounded-lg bg-[#4CDFD5] px-3 font-bold text-[#083a37]"
      >
        새 순위로 보기
      </button>
    </div>
  );
};
