import { useState } from "react";
import type { JobRating } from "../../../types/jobCard";
import { Modal } from "../../common/Modal";
import { RatingForm } from "./RatingForm";

interface EditorProps {
  rating: JobRating;
  isSaving: boolean;
  onSave: (rating: JobRating | null) => Promise<boolean>;
  onClose: () => void;
}

interface Props extends EditorProps {
  isOpen: boolean;
  title: string;
}

const RatingEditor = ({ rating, isSaving, onSave, onClose }: EditorProps) => {
  const [draft, setDraft] = useState(rating);
  const submit = async (next: JobRating | null) => {
    if (await onSave(next)) onClose();
  };

  return (
    <>
      <RatingForm rating={draft} onChange={setDraft} />
      <div className="mt-6 flex items-center justify-between">
        <button
          type="button"
          disabled={isSaving}
          onClick={() => submit(null)}
          className="min-h-10 text-sm text-gray-500 underline"
        >
          평점 지우기
        </button>
        <button
          type="button"
          disabled={isSaving}
          onClick={() => submit(draft)}
          className="min-h-10 rounded-xl bg-[#4CDFD5] px-6 text-sm font-bold text-[#083a37] disabled:opacity-60"
        >
          {isSaving ? "저장하는 중" : "저장"}
        </button>
      </div>
    </>
  );
};

/** 총점은 이미 저장된 상태로 열림. 저장을 누르면 나머지까지 저장 */
export const RatingModal = ({ isOpen, title, onClose, ...editor }: Props) => (
  <Modal isOpen={isOpen} onClose={onClose} title={title}>
    {/* 닫으면 쓰던 값을 버리고, 다시 열 때 저장된 값에서 시작 */}
    {isOpen && <RatingEditor {...editor} onClose={onClose} />}
  </Modal>
);
