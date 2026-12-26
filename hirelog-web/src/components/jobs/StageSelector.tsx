import { useState } from "react";
import { TbChevronDown, TbChevronUp } from "react-icons/tb";
import {
  HIRING_STAGE_LABELS,
  HIRING_STAGE_RESULT_LABELS,
  type HiringStage,
  type HiringStageView,
} from "../../types/jobSummary";
import { latestStageOf, STAGE_ORDER, type StageRecords } from "./hiringStages";

const LatestStage = ({ stage }: { stage: HiringStageView }) => (
  <>
    <span className="text-sm font-semibold text-gray-700">
      {HIRING_STAGE_LABELS[stage.stage]}
    </span>
    {stage.result ? (
      <span className="rounded-full bg-[#3FB6B2]/15 px-2.5 py-1 text-xs font-bold text-[#237b78]">
        {HIRING_STAGE_RESULT_LABELS[stage.result]}
      </span>
    ) : (
      <span className="rounded-full bg-gray-100 px-2.5 py-1 text-xs text-gray-500">
        미설정
      </span>
    )}
  </>
);

const StageButton = ({
  stage,
  record,
  active,
  onClick,
}: {
  stage: HiringStage;
  record?: HiringStageView;
  active: boolean;
  onClick: () => void;
}) => (
  <button
    onClick={onClick}
    className={`flex w-full items-center justify-between rounded-xl px-3 py-2 text-left text-sm font-semibold transition ${
      active
        ? "bg-[#3FB6B2] text-white"
        : "bg-gray-100 text-gray-600 hover:bg-gray-200"
    }`}
  >
    <span>{HIRING_STAGE_LABELS[stage]}</span>
    {record?.result && (
      <span
        className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
          record.result === "PENDING"
            ? "bg-gray-200 text-gray-600"
            : "bg-[#3FB6B2]/20 text-[#237b78]"
        }`}
      >
        {HIRING_STAGE_RESULT_LABELS[record.result]}
      </span>
    )}
  </button>
);

/** 준비 기록에서 전형 단계를 고르는 칸. 접으면 최신 전형만 보임 */
export const StageSelector = ({
  stages,
  activeStage,
  onSelect,
}: {
  stages: StageRecords;
  activeStage: HiringStage;
  onSelect: (stage: HiringStage) => void;
}) => {
  const [collapsed, setCollapsed] = useState(false);
  const latest = latestStageOf(stages);
  const Chevron = collapsed ? TbChevronDown : TbChevronUp;

  return (
    <div className="rounded-2xl border bg-white p-4">
      <button
        type="button"
        onClick={() => setCollapsed((prev) => !prev)}
        className="mb-3 flex w-full items-center justify-between rounded-xl px-1 py-1 text-left"
      >
        <p className="text-xs font-semibold uppercase tracking-wider text-gray-400">
          단계 선택
        </p>
        <Chevron className="text-gray-500" size={16} />
      </button>

      {collapsed ? (
        <div className="rounded-xl border border-gray-200 bg-gray-50/70 p-3">
          <p className="text-xs font-semibold text-gray-500">최신 전형 상태</p>
          {latest ? (
            <div className="mt-2 flex items-center justify-between gap-2">
              <LatestStage stage={latest} />
            </div>
          ) : (
            <p className="mt-2 text-sm text-gray-500">
              아직 기록된 전형이 없습니다.
            </p>
          )}
        </div>
      ) : (
        <div className="space-y-2">
          {STAGE_ORDER.map((stage) => (
            <StageButton
              key={stage}
              stage={stage}
              record={stages[stage]}
              active={activeStage === stage}
              onClick={() => onSelect(stage)}
            />
          ))}
        </div>
      )}
    </div>
  );
};

const NOTE_PREVIEW_LENGTH = 100;

const previewOf = (note?: string) => {
  const text = note?.trim();
  if (!text) return "메모가 아직 없습니다.";
  return text.length > NOTE_PREVIEW_LENGTH
    ? `${text.slice(0, NOTE_PREVIEW_LENGTH)}...`
    : text;
};

/** 접은 준비 메모 자리에 보이는 최신 전형과 메모 앞부분 */
export const LatestStageMemo = ({ stages }: { stages: StageRecords }) => {
  const latest = latestStageOf(stages);
  return (
    <div className="space-y-3 rounded-xl border border-gray-200 bg-gray-50/70 p-4">
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm font-semibold text-gray-700">최신 전형 상태</p>
        {latest ? (
          <div className="flex items-center gap-2">
            <LatestStage stage={latest} />
          </div>
        ) : (
          <span className="text-xs text-gray-500">기록 없음</span>
        )}
      </div>
      <p className="text-sm leading-6 text-gray-600">
        {previewOf(latest?.note)}
      </p>
    </div>
  );
};
