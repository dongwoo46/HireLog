import type { ReactNode } from "react";
import type { JobRating, RatingAspect } from "../../../types/jobCard";
import { ToggleChip } from "../../common/ToggleChip";
import { ASPECT_GROUPS, INTENTS, type AspectOption } from "./ratingOptions";
import { StarInput } from "./StarInput";

const MAX_NOTE_LENGTH = 1000;

interface Props {
  rating: JobRating;
  onChange: (rating: JobRating) => void;
}

const without = <T,>(
  values: Partial<Record<RatingAspect, T>>,
  aspect: RatingAspect,
) => {
  const rest = { ...values };
  delete rest[aspect];
  return rest;
};

/** 같은 점수를 다시 누르면 그 항목을 비움 */
const withAspect = (
  rating: JobRating,
  aspect: RatingAspect,
  score: number,
): JobRating =>
  rating.aspects[aspect] === score
    ? {
        ...rating,
        aspects: without(rating.aspects, aspect),
        reasons: without(rating.reasons, aspect),
      }
    : { ...rating, aspects: { ...rating.aspects, [aspect]: score } };

const withReason = (
  rating: JobRating,
  aspect: RatingAspect,
  code: string,
): JobRating => {
  const chosen = rating.reasons[aspect] ?? [];
  const next = chosen.includes(code)
    ? chosen.filter((item) => item !== code)
    : [...chosen, code];
  return { ...rating, reasons: { ...rating.reasons, [aspect]: next } };
};

const AspectRow = ({
  option: { aspect, label, reasons },
  rating,
  onChange,
}: Props & { option: AspectOption }) => (
  <div className="border-t border-gray-100 py-2.5">
    <div className="flex items-center justify-between gap-3">
      <span className="text-sm font-semibold text-gray-800">{label}</span>
      <StarInput
        label={label}
        value={rating.aspects[aspect]}
        onChange={(score) => onChange(withAspect(rating, aspect, score))}
      />
    </div>
    {rating.aspects[aspect] && (
      <div className="mt-2 flex flex-wrap gap-1.5">
        {reasons.map(([code, reason]) => (
          <ToggleChip
            key={code}
            selected={rating.reasons[aspect]?.includes(code) ?? false}
            onClick={() => onChange(withReason(rating, aspect, code))}
          >
            {reason}
          </ToggleChip>
        ))}
      </div>
    )}
  </div>
);

/** 총점, 지원 의향, 항목별 별점과 이유, 메모. children 은 지원 의향 아래에 놓음 */
export const RatingForm = ({
  rating,
  onChange,
  children,
  isSaving,
}: Props & {
  children?: ReactNode;
  /** 별을 누르면 바로 저장하는 곳에서 저장 중 */
  isSaving?: boolean;
}) => (
  <div className="space-y-6">
    <div className="flex flex-col items-center gap-1">
      <StarInput
        label="총점"
        value={rating.total}
        onChange={(total) => onChange({ ...rating, total })}
        size={44}
        disabled={isSaving}
      />
    </div>

    <section>
      <h4 className="mb-2 text-sm font-bold text-gray-900">지원 의향</h4>
      <div className="flex flex-wrap gap-1.5">
        {INTENTS.map(([intent, label]) => (
          <ToggleChip
            key={intent}
            selected={rating.applyIntent === intent}
            onClick={() =>
              onChange({
                ...rating,
                applyIntent: rating.applyIntent === intent ? null : intent,
              })
            }
          >
            {label}
          </ToggleChip>
        ))}
      </div>
    </section>

    {children}

    <p className="text-sm text-gray-500">
      특별히 좋거나 싫은 항목만 골라 주세요.
    </p>
    {ASPECT_GROUPS.map(({ title, aspects }) => (
      <section key={title}>
        <h4 className="mb-1 text-sm font-bold text-gray-900">{title}</h4>
        {aspects.map((option) => (
          <AspectRow
            key={option.aspect}
            option={option}
            rating={rating}
            onChange={onChange}
          />
        ))}
      </section>
    ))}

    <label className="block text-sm font-bold text-gray-900">
      메모
      <textarea
        value={rating.note ?? ""}
        maxLength={MAX_NOTE_LENGTH}
        rows={3}
        onChange={(e) => onChange({ ...rating, note: e.target.value })}
        className="mt-2 w-full rounded-xl border border-gray-200 p-3 text-sm font-normal outline-none focus:border-[#3FB6B2]"
      />
    </label>
  </div>
);
