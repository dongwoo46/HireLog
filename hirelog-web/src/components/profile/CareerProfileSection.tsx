import type { ChangeEvent } from "react";
import { useCareerProfile } from "../../hooks/useCareerProfile";
import type { CareerProfileStatus } from "../../services/careerProfileService";

const DATE_LENGTH = 10;
const MINUTE_LENGTH = 16;

const syncText = (status: CareerProfileStatus | undefined): string | null =>
  status?.lastSyncedAt
    ? `맥북과 마지막으로 동기화: ${status.lastSyncedAt.slice(0, MINUTE_LENGTH).replace("T", " ")}`
    : null;

const statusText = (
  status: CareerProfileStatus | undefined,
  hasFailed: boolean,
): string => {
  if (hasFailed)
    return "올린 기록을 불러오지 못했어요. 잠시 뒤에 다시 열어 주세요.";
  if (!status) return "불러오는 중이에요.";
  if (!status.uploadedAt) return "아직 올린 파일이 없어요.";
  return `${status.uploadedAt.slice(0, DATE_LENGTH)}에 올림 (${status.createdOn}에 만든 파일)`;
};

/** 맥북에서 만든 커리어 파일 올리기. 나만 씀 */
export const CareerProfileSection = () => {
  const { status, hasFailed, isUploading, uploadFile } = useCareerProfile();

  const synced = syncText(status);

  const handleChange = (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    // 같은 파일을 고쳐서 다시 골라도 change 가 나게 비움
    event.target.value = "";
    if (file) void uploadFile(file);
  };

  return (
    <div className="space-y-4 rounded-3xl border border-[#4CDFD5]/20 bg-white p-6 shadow-sm sm:p-10">
      <div>
        <h2 className="text-lg font-bold text-gray-900">추천용 커리어 파일</h2>
        <p className="mt-1 text-sm text-gray-500">
          관심 공고와 내 경험에 맞는 공고를 찾을 때 써요. 맥북 도구가 만든
          파일에는 숫자만 들어 있고, 새로 올리면 이전 파일을 바꿔요.
        </p>
      </div>
      <p className="text-sm text-gray-700" role="status">
        {statusText(status, hasFailed)}
      </p>
      {synced && <p className="text-sm text-gray-500">{synced}</p>}
      <label className="inline-flex min-h-11 cursor-pointer items-center rounded-xl bg-[#4CDFD5] px-6 text-sm font-bold text-[#083a37] focus-within:ring-4 focus-within:ring-[#4CDFD5]/30 has-disabled:cursor-default has-disabled:opacity-60">
        {isUploading ? "올리는 중" : "파일 고르기"}
        <input
          type="file"
          accept="application/json,.json"
          className="sr-only"
          disabled={isUploading}
          onChange={handleChange}
        />
      </label>
    </div>
  );
};
