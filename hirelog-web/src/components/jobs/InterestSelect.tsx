import { useEffect, useRef, useState } from "react";
import { TbBookmark, TbBookmarkFilled } from "react-icons/tb";
import { useBookmark } from "../../hooks/useBookmark";
import type { CompanyInterestLevel } from "../../types/jobCard";
import type { JobSummaryView } from "../../types/jobSummary";
import { INTERESTS } from "./rating/ratingOptions";

const STYLES: Record<CompanyInterestLevel, string> = {
  TOP: "border-gray-900 bg-gray-900 text-white",
  INTERESTED: "border-[#3FB6B2]/50 bg-[#3FB6B2]/10 text-[#1f7f7b]",
  WATCHING: "border-gray-200 bg-gray-100 text-gray-600",
  EXCLUDED: "border-rose-200 bg-rose-50 text-rose-700",
};
const EMPTY_STYLE = "border-gray-300 bg-white text-gray-500";

/** 바깥을 누르거나 Esc 를 누르면 닫힘 */
const useDismiss = (isOpen: boolean, close: () => void) => {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!isOpen) return;
    const handlePointer = (event: PointerEvent) => {
      if (!ref.current?.contains(event.target as Node)) close();
    };
    const handleKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") close();
    };
    document.addEventListener("pointerdown", handlePointer);
    document.addEventListener("keydown", handleKey);
    return () => {
      document.removeEventListener("pointerdown", handlePointer);
      document.removeEventListener("keydown", handleKey);
    };
  }, [isOpen, close]);
  return ref;
};

interface MenuProps {
  /** 이 공고를 저장하지도 제외하지도 않았으면 null */
  current: CompanyInterestLevel | null;
  /** 저장하거나 제외했을 때만 있음 */
  releaseLabel: string | null;
  onSave: (level: CompanyInterestLevel) => void;
  onRelease: () => void;
}

const LevelMenu = ({ current, releaseLabel, onSave, onRelease }: MenuProps) => (
  <ul className="absolute right-0 top-full z-20 mt-1 w-56 rounded-xl border border-gray-200 bg-white p-1.5 shadow-lg">
    {INTERESTS.map(({ level, label, hint }) => (
      <li key={level}>
        <button
          type="button"
          aria-pressed={level === current}
          onClick={() => onSave(level)}
          className={`flex min-h-10 w-full items-center gap-2 rounded-lg px-2.5 text-left text-xs hover:bg-gray-50 ${level === current ? "bg-gray-100" : ""}`}
        >
          <b className="w-14 shrink-0 text-gray-900">{label}</b>
          <span className="text-gray-500">{hint}</span>
        </button>
      </li>
    ))}
    {releaseLabel && (
      <li>
        <button
          type="button"
          onClick={onRelease}
          className="min-h-10 w-full rounded-lg px-2.5 text-left text-xs text-gray-500 hover:bg-gray-50"
        >
          {releaseLabel}
        </button>
      </li>
    )}
  </ul>
);

const labelOf = (level: CompanyInterestLevel | null, isSaved: boolean) =>
  INTERESTS.find((item) => item.level === level)?.label ??
  (isSaved ? "저장됨" : "저장");

const currentOf = (level: CompanyInterestLevel | null, isSaved: boolean) =>
  isSaved || level === "EXCLUDED" ? level : null;

const releaseLabelOf = (
  level: CompanyInterestLevel | null,
  isSaved: boolean,
) => {
  if (level === "EXCLUDED") return "제외 해제";
  return isSaved ? "저장 해제" : null;
};

/** 같은 회사의 다른 공고만 저장했으면 단계는 보이지만 이 공고는 저장 전 */
const spokenLabel = (
  { brandName }: JobSummaryView,
  level: CompanyInterestLevel | null,
  isSaved: boolean,
) =>
  `${brandName} ${labelOf(level, isSaved)}${currentOf(level, isSaved) === level ? "" : ", 이 공고는 저장 안 함"}`;

/** 저장 단추. 회사를 아는 공고는 관심 단계를 골라 저장 */
export const InterestSelect = ({ summary }: { summary: JobSummaryView }) => {
  const { isSaved, level, hasCompany, save, release } = useBookmark(summary);
  const current = currentOf(level, isSaved);
  const [isOpen, setIsOpen] = useState(false);
  const [close] = useState(() => () => setIsOpen(false));
  const ref = useDismiss(isOpen, close);
  const Icon = isSaved ? TbBookmarkFilled : TbBookmark;

  const press = () => {
    if (hasCompany) setIsOpen((open) => !open);
    else if (isSaved) release();
    else save(null);
  };

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        aria-expanded={hasCompany ? isOpen : undefined}
        aria-label={spokenLabel(summary, level, isSaved)}
        onClick={press}
        className={`flex min-h-7 items-center gap-1 whitespace-nowrap rounded-full border px-2.5 text-xs font-bold ${level ? STYLES[level] : EMPTY_STYLE}`}
      >
        <Icon size={14} aria-hidden />
        {labelOf(level, isSaved)}
      </button>
      {isOpen && (
        <LevelMenu
          current={current}
          releaseLabel={releaseLabelOf(level, isSaved)}
          onSave={(next) => {
            close();
            if (next !== current) save(next);
          }}
          onRelease={() => {
            close();
            release();
          }}
        />
      )}
    </div>
  );
};
