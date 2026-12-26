import type { HiringStage, HiringStageView } from "../../types/jobSummary";

export type StageRecords = Partial<Record<HiringStage, HiringStageView>>;

export const STAGE_ORDER: HiringStage[] = [
  "DOCUMENT",
  "CODING_TEST",
  "ASSIGNMENT",
  "INTERVIEW_1",
  "INTERVIEW_2",
  "INTERVIEW_3",
  "FINAL_INTERVIEW",
  "COFFEE_CHAT",
];

/** 가장 나중에 기록한 전형 */
export const latestStageOf = (
  stages: StageRecords,
): HiringStageView | undefined =>
  STAGE_ORDER.flatMap((stage) => stages[stage] ?? []).sort(
    (a, b) =>
      new Date(b.recordedAt).getTime() - new Date(a.recordedAt).getTime(),
  )[0];
