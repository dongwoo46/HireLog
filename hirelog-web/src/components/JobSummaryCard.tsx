import { Link } from "react-router-dom";
import type { JobSummaryView } from "../types/jobSummary";
import { deadlineOf } from "../utils/jobCard";
import { openingPath, type OpenedFrom } from "../utils/jobOpening";
import { RECOMMENDED_SORT } from "../utils/jobSearchFilter";
import { InterestSelect } from "./jobs/InterestSelect";
import { CompanyNameLink } from "./jobs/CompanyNameLink";
import {
  CompanyFacts,
  CompanyIntro,
  JudgementLines,
  PostingMeta,
  PreviewLines,
  TechList,
} from "./jobs/JobCardSections";
import { RecommendationReasons } from "./jobs/RecommendationReasons";
import { JobRatingControl } from "./jobs/rating/JobRatingControl";

interface Props {
  summary: JobSummaryView;
  /** 상세를 연 기록에 함께 남김 */
  openedFrom: OpenedFrom;
  /** 평가 화면처럼 별점 입력이 따로 있으면 false */
  canRate?: boolean;
}

const CardFooter = ({ summary, canRate }: Omit<Props, "openedFrom">) => {
  const deadline = deadlineOf(summary);
  return (
    <div className="mt-auto flex items-center gap-2 border-t border-gray-100 pt-2.5 text-xs text-gray-500">
      <span
        className={`font-bold ${deadline.urgent ? "text-rose-700" : "text-gray-700"}`}
      >
        {deadline.label}
      </span>
      {summary.createdAt && (
        <span>{summary.createdAt.slice(5, 10).replace("-", ".")} 등록</span>
      )}
      {/* 회원별 값이 붙은 응답에만 judgement 가 있음 */}
      {canRate && summary.judgement && (
        <div className="relative z-10 ml-auto">
          <JobRatingControl
            jobSummaryId={summary.id}
            title={`${summary.brandName} · ${summary.brandPositionName}`}
            saved={summary.rating}
          />
        </div>
      )}
    </div>
  );
};

export const JobSummaryCard = ({
  summary,
  openedFrom,
  canRate = true,
}: Props) => (
  <article
    className={`relative flex h-full min-w-0 flex-col gap-2.5 rounded-xl border border-gray-200 bg-white p-4 transition-shadow hover:shadow-md ${summary.closed ? "opacity-70" : ""}`}
  >
    <div className="flex items-center gap-2">
      <CompanyNameLink
        summary={summary}
        className="text-lg font-bold leading-snug text-gray-900"
      />
      <div className="relative z-10 ml-auto shrink-0">
        <InterestSelect summary={summary} />
      </div>
    </div>
    <CompanyIntro summary={summary} />

    <h3 className="border-t border-gray-100 pt-2.5 text-base font-bold leading-snug text-gray-900">
      {/* 카드 전체가 눌리게 링크 영역을 넓힘. 위의 단추들은 z-10 */}
      <Link
        to={openingPath(summary.id, openedFrom)}
        className="line-clamp-2 break-keep after:absolute after:inset-0 after:rounded-xl"
      >
        {summary.brandPositionName}
      </Link>
    </h3>
    <PostingMeta summary={summary} />
    {/* 평가 화면에서는 추천을 보고 별점을 따라 매기지 않게 숨김 */}
    {canRate && summary.recommendation && (
      <RecommendationReasons recommendation={summary.recommendation} />
    )}
    {openedFrom.sortBy === RECOMMENDED_SORT && !summary.recommendation && (
      <p className="rounded-lg border border-dashed border-gray-200 px-3 py-2 text-xs text-gray-500">
        추천 점수 계산 전
      </p>
    )}
    <TechList summary={summary} />
    <PreviewLines title="주요 업무" lines={summary.responsibilityLines} />
    <PreviewLines title="자격 요건" lines={summary.requirementLines} />
    {summary.judgement && <CompanyFacts summary={summary} />}
    <JudgementLines summary={summary} />
    <CardFooter summary={summary} canRate={canRate} />
  </article>
);
