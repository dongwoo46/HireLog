import type { JobRating } from "../types/jobCard";

// 서버 JobRatingReq 의 다듬기와 같은 기준: 빈 이유와 공백 메모는 없는 값
const contentOf = ({ total, aspects, reasons, applyIntent, note }: JobRating) =>
  JSON.stringify([
    total,
    Object.entries(aspects).sort(),
    Object.entries(reasons)
      .filter(([, codes]) => codes.length > 0)
      .map(([aspect, codes]) => [aspect, [...codes].sort()])
      .sort(),
    applyIntent ?? null,
    note?.trim() || null,
  ]);

export const hasSameRating = (
  draft: JobRating,
  saved: JobRating | null,
): boolean => saved != null && contentOf(draft) === contentOf(saved);

export const saveLabel = (isSaving: boolean, saved: JobRating | null) => {
  if (isSaving) return "저장하는 중";
  return saved ? "수정" : "저장";
};
