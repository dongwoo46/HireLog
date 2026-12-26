const StarIcon = ({ className }: { className?: string }) => (
  <svg
    viewBox="0 0 24 24"
    className={`${className || ""}`}
    fill="currentColor"
    aria-hidden="true"
  >
    <path d="M12 2.6l2.9 5.88 6.49.94-4.7 4.58 1.11 6.46L12 17.43l-5.8 3.05 1.11-6.46-4.7-4.58 6.49-.94L12 2.6z" />
  </svg>
);

const normalizeScore = (value: number) => {
  if (!Number.isFinite(value)) return 1;
  return Math.min(10, Math.max(1, Math.round(value)));
};

const getScoreColor = (score: number) => {
  if (score <= 2) return "text-rose-500";
  if (score <= 4) return "text-orange-500";
  if (score <= 6) return "text-amber-500";
  if (score <= 8) return "text-emerald-500";
  return "text-[#3FB6B2]";
};

const getScoreBgColor = (score: number) => {
  if (score <= 2) return "bg-rose-50 text-rose-700 border-rose-200";
  if (score <= 4) return "bg-orange-50 text-orange-700 border-orange-200";
  if (score <= 6) return "bg-amber-50 text-amber-700 border-amber-200";
  if (score <= 8) return "bg-emerald-50 text-emerald-700 border-emerald-200";
  return "bg-[#3FB6B2]/10 text-[#2b8f8c] border-[#3FB6B2]/30";
};

export const DynamicStarDisplay = ({
  label,
  value,
}: {
  label: string;
  value: number;
}) => {
  const score = normalizeScore(value);
  const colorClass = getScoreColor(score);
  const bgBadgeClass = getScoreBgColor(score);

  return (
    <div className="flex flex-1 items-center justify-between md:justify-start md:gap-4 lg:gap-6">
      <span className="text-sm font-bold text-gray-700">{label}</span>
      <div className="flex items-center gap-2">
        <div className="flex items-center gap-1">
          {[0, 1, 2, 3, 4].map((idx) => {
            const starValue = score / 2;
            const fill = Math.max(0, Math.min(1, starValue - idx));
            return (
              <div key={`${label}-${idx}`} className="relative h-6 w-6">
                <StarIcon className="h-6 w-6 text-gray-200" />
                {fill > 0 && (
                  <div
                    className="absolute inset-0 overflow-hidden"
                    style={{ width: `${fill * 100}%` }}
                  >
                    <StarIcon
                      className={`h-6 w-6 max-w-none drop-shadow-sm transition-colors duration-300 ${colorClass}`}
                    />
                  </div>
                )}
              </div>
            );
          })}
        </div>
        <span
          className={`inline-flex min-w-[3.5rem] justify-center ml-1 items-center rounded-full border px-2.5 py-0.5 text-xs font-black tabular-nums shadow-sm transition-colors duration-300 ${bgBadgeClass}`}
        >
          {score}{" "}
          <span className="text-[10px] ml-0.5 opacity-60 font-semibold text-inherit">
            / 10
          </span>
        </span>
      </div>
    </div>
  );
};

export const DynamicStarSelector = ({
  label,
  value,
  onChange,
}: {
  label: string;
  value: number;
  onChange: (value: number) => void;
}) => {
  const score = normalizeScore(value);
  const colorClass = getScoreColor(score);
  const bgBadgeClass = getScoreBgColor(score);

  return (
    <div className="flex flex-col rounded-2xl border border-gray-100 bg-gray-50/50 p-5 shadow-sm transition-all hover:bg-white hover:shadow-md">
      <div className="mb-4 flex items-center justify-between">
        <span className="text-sm font-bold text-gray-800">{label}</span>
        <span
          className={`rounded-full px-3 py-1 text-xs font-black border tabular-nums transition-colors duration-300 ${bgBadgeClass}`}
        >
          {score}{" "}
          <span className="opacity-60 text-[10px] ml-0.5 font-semibold text-inherit">
            / 10
          </span>
        </span>
      </div>
      <div className="flex flex-col items-center">
        <div className="mb-2 flex items-center gap-2">
          {[0, 1, 2, 3, 4].map((idx) => {
            const starValue = score / 2;
            const fill = Math.max(0, Math.min(1, starValue - idx));
            return (
              <div
                key={idx}
                className="relative h-10 w-10 transition-transform hover:scale-110"
              >
                <StarIcon className="h-10 w-10 text-gray-200" />
                {fill > 0 && (
                  <div
                    className="absolute inset-0 overflow-hidden"
                    style={{ width: `${fill * 100}%` }}
                  >
                    <StarIcon
                      className={`h-10 w-10 max-w-none drop-shadow-sm transition-colors duration-300 ${colorClass}`}
                    />
                  </div>
                )}
                <button
                  type="button"
                  aria-label={`${label} ${idx * 2 + 1}점`}
                  onClick={() => onChange(idx * 2 + 1)}
                  className="absolute left-0 top-0 h-full w-1/2 cursor-pointer outline-none"
                />
                <button
                  type="button"
                  aria-label={`${label} ${idx * 2 + 2}점`}
                  onClick={() => onChange(idx * 2 + 2)}
                  className="absolute right-0 top-0 h-full w-1/2 cursor-pointer outline-none"
                />
              </div>
            );
          })}
        </div>
        <p className="text-[11px] font-medium text-gray-400">
          1점 ~ 10점 단위로 평가할 수 있습니다
        </p>
      </div>
    </div>
  );
};
