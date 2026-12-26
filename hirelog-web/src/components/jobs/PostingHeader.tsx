import type { ReactNode } from "react";
import type { PositionOption } from "../../services/jobPositionService";
import {
  COMPANY_SIZE_LABELS,
  isKnownValue,
  positionLabelOf,
  type JobSummaryDetailView,
} from "../../types/jobSummary";
import { DOMAIN_LABELS } from "./domainLabels";
import { PositionEditor } from "./PositionEditor";

interface Props {
  jd: JobSummaryDetailView;
  canCorrectPosition: boolean;
  onPositionCorrected: (position: PositionOption) => void;
}

const Chip = ({ children }: { children: ReactNode }) => (
  <span className="rounded-full border border-white/35 bg-white/10 px-3 py-1">
    {children}
  </span>
);

const sizeLabelOf = (size: string) =>
  COMPANY_SIZE_LABELS[size as keyof typeof COMPANY_SIZE_LABELS] ?? size;

/** 공고 상세의 회사명, 제목, 직무와 조건 */
export const PostingHeader = ({
  jd,
  canCorrectPosition,
  onPositionCorrected,
}: Props) => (
  <div className="mb-10 rounded-3xl bg-gradient-to-r from-[#3FB6B2] to-[#6EC8A7] p-8 text-white shadow-lg">
    <h1 className="mb-1 text-3xl font-black">{jd.brandName}</h1>
    <h2 className="text-lg font-semibold">{jd.brandPositionName}</h2>
    <div className="mt-3 flex flex-wrap items-center gap-2 text-xs font-semibold text-white/95">
      {jd.closed && (
        <span className="rounded-full bg-gray-900/70 px-3 py-1">마감</span>
      )}
      {jd.careerYears && <Chip>{jd.careerYears}</Chip>}
      {isKnownValue(jd.companyDomain) && (
        <Chip>{DOMAIN_LABELS[jd.companyDomain] ?? jd.companyDomain}</Chip>
      )}
      {isKnownValue(jd.companySize) && (
        <Chip>{sizeLabelOf(jd.companySize)}</Chip>
      )}
      {jd.positionName && <Chip>{positionLabelOf(jd.positionName)}</Chip>}
      {jd.contentChangedAt && (
        <Chip>내용 변경 확인 {jd.contentChangedAt.slice(0, 10)}</Chip>
      )}
      {canCorrectPosition && (
        <PositionEditor
          jobId={jd.id}
          positionId={jd.positionId}
          onCorrected={onPositionCorrected}
        />
      )}
    </div>
  </div>
);
