import { TbStar, TbStarFilled } from "react-icons/tb";

const SCORES = [1, 2, 3, 4, 5];

interface Props {
  label: string;
  value?: number;
  onChange: (value: number) => void;
  /** 별 하나의 크기(px) */
  size?: number;
  disabled?: boolean;
}

/** 1~5점 별점 입력 */
export const StarInput = ({
  label,
  value = 0,
  onChange,
  size = 20,
  disabled,
}: Props) => (
  <div role="group" aria-label={label} className="flex">
    {SCORES.map((score) => (
      <button
        key={score}
        type="button"
        disabled={disabled}
        aria-label={`${label} ${score}점`}
        aria-pressed={value === score}
        onClick={() => onChange(score)}
        className="grid min-h-7 min-w-6 place-items-center rounded transition-transform hover:scale-110 disabled:cursor-wait"
      >
        {score <= value ? (
          <TbStarFilled size={size} className="text-amber-400" />
        ) : (
          <TbStar size={size} className="text-gray-400" />
        )}
      </button>
    ))}
  </div>
);
