import { useState } from "react";
import { useJobRating } from "../../../hooks/useJobRating";
import type { JobRating } from "../../../types/jobCard";
import { RatingModal } from "./RatingModal";
import { StarInput } from "./StarInput";

interface Props {
  jobSummaryId: number;
  title: string;
  saved?: JobRating | null;
  size?: number;
}

const newRating = (total: number): JobRating => ({
  total,
  aspects: {},
  reasons: {},
  source: "DIRECT",
});

/** 별을 누르면 총점을 바로 저장하고 항목별 평가 창을 엶 */
export const JobRatingControl = ({
  jobSummaryId,
  title,
  saved,
  size,
}: Props) => {
  const { rating, isSaving, save } = useJobRating(jobSummaryId, saved);
  const [isOpen, setIsOpen] = useState(false);

  const handleStar = async (total: number) => {
    const next = rating ? { ...rating, total } : newRating(total);
    if (await save(next)) setIsOpen(true);
  };

  return (
    <>
      <StarInput
        label="내 평점"
        value={rating?.total}
        onChange={handleStar}
        size={size}
        disabled={isSaving}
      />
      {rating && (
        <RatingModal
          isOpen={isOpen}
          title={title}
          rating={rating}
          isSaving={isSaving}
          onSave={save}
          onClose={() => setIsOpen(false)}
        />
      )}
    </>
  );
};
