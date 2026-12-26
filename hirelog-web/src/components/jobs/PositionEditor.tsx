import { useState } from "react";
import { isAxiosError } from "axios";
import { toast } from "react-toastify";
import {
  jobPositionService,
  type PositionOption,
} from "../../services/jobPositionService";
import { positionLabelOf } from "../../types/jobSummary";

interface Props {
  jobId: number;
  positionId?: number;
  onCorrected: (position: PositionOption) => void;
}

const messageOf = (error: unknown): string =>
  (isAxiosError(error) && error.response?.data?.message) ||
  "직무를 고치지 못했어요. 잠시 뒤 다시 시도해 주세요.";

/** 관리자가 공고의 직무를 고치는 버튼과 선택 상자 */
export const PositionEditor = ({ jobId, positionId, onCorrected }: Props) => {
  const [options, setOptions] = useState<PositionOption[] | null>(null);
  const [selectedId, setSelectedId] = useState(positionId);
  const [busy, setBusy] = useState(false);

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    try {
      await action();
    } catch (error) {
      console.error(error);
      toast.error(messageOf(error));
    } finally {
      setBusy(false);
    }
  };

  const open = () =>
    run(async () => {
      setSelectedId(positionId);
      setOptions(await jobPositionService.findAll());
    });

  const save = () =>
    run(async () => {
      const position = options?.find(({ id }) => id === selectedId);
      if (!position) return;
      await jobPositionService.correct(jobId, position.id);
      onCorrected(position);
      setOptions(null);
      toast.success("직무를 고쳤어요.");
    });

  if (!options) {
    return (
      <button
        type="button"
        onClick={open}
        disabled={busy}
        className="rounded-full bg-white px-3 py-1 text-[#237b78] transition hover:bg-white/90 disabled:opacity-60"
      >
        {busy ? "불러오는 중..." : "직무 고치기"}
      </button>
    );
  }

  return (
    <div className="flex w-full flex-wrap items-center gap-2 sm:w-auto">
      <select
        aria-label="새 직무"
        value={selectedId ?? ""}
        onChange={(e) => setSelectedId(Number(e.target.value))}
        className="min-w-0 max-w-full rounded-lg bg-white px-2 py-1.5 text-gray-700"
      >
        {options.map(({ id, name }) => (
          <option key={id} value={id}>
            {positionLabelOf(name)}
          </option>
        ))}
      </select>
      <button
        type="button"
        onClick={save}
        disabled={busy || selectedId === positionId}
        className="rounded-lg bg-gray-900 px-3 py-1.5 text-white disabled:opacity-50"
      >
        {busy ? "저장 중..." : "저장"}
      </button>
      <button
        type="button"
        onClick={() => setOptions(null)}
        disabled={busy}
        className="rounded-lg border border-white/60 px-3 py-1.5"
      >
        취소
      </button>
    </div>
  );
};
