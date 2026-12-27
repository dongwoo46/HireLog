import { Link } from "react-router-dom";
import type { RecommendComputeState } from "../../hooks/useRecommendCompute";
import type { RankingView } from "../../types/recommendation";
import {
  computeNotice,
  type ComputeAction,
} from "../../utils/recommendCompute";

interface Props {
  ranking: RankingView;
  recommend: RecommendComputeState;
  onReload: () => void;
}

const BUTTON =
  "inline-flex min-h-9 shrink-0 items-center rounded-lg px-3 text-sm font-bold disabled:opacity-60";
const FILLED = "bg-[#4CDFD5] text-[#083a37]";
const OUTLINED = "border border-gray-200 bg-white text-gray-700";

const COMPUTE_LABELS: Partial<Record<ComputeAction, string>> = {
  COMPUTE: "지금 계산",
  RETRY: "다시 계산",
  COMPUTING: "계산 중",
  UNAVAILABLE: "지금 계산",
};

const PRESSABLE: ComputeAction[] = ["COMPUTE", "RETRY"];

interface ActionProps {
  action: ComputeAction;
  isRequesting: boolean;
  onCompute: () => void;
  onReload: () => void;
}

const NoticeAction = ({
  action,
  isRequesting,
  onCompute,
  onReload,
}: ActionProps) => {
  if (action === "PROFILE")
    return (
      <Link to="/profile" className={`${BUTTON} ${FILLED}`}>
        프로필로 가기
      </Link>
    );
  if (action === "RELOAD")
    return (
      <button
        type="button"
        onClick={onReload}
        className={`${BUTTON} ${FILLED}`}
      >
        새 순위로 보기
      </button>
    );
  return (
    <button
      type="button"
      disabled={isRequesting || !PRESSABLE.includes(action)}
      onClick={onCompute}
      className={`${BUTTON} ${OUTLINED}`}
    >
      {isRequesting ? "시작하는 중" : COMPUTE_LABELS[action]}
    </button>
  );
};

/** 추천순 목록 위의 안내와 «지금 계산». 순위가 바뀌어도 목록을 저절로 바꾸지 않음 */
export const RankingNotice = ({ ranking, recommend, onReload }: Props) => {
  const { compute, pressedAt, isRequesting, request } = recommend;
  const { text, action } = computeNotice(ranking, compute, pressedAt);
  // 목록을 내린 뒤에도 새 순위를 알 수 있게 위에 붙임
  const place =
    action === "RELOAD"
      ? "sticky top-20 z-20 border-[#3FB6B2]/40 shadow-md"
      : "border-gray-200";
  return (
    <div
      className={`mb-3 flex items-center justify-between gap-3 rounded-xl border bg-white px-4 py-2 text-sm text-gray-700 ${place}`}
    >
      <p role="status" className="min-w-0 break-keep">
        {text}
      </p>
      <NoticeAction
        action={action}
        isRequesting={isRequesting}
        onCompute={request}
        onReload={onReload}
      />
    </div>
  );
};
