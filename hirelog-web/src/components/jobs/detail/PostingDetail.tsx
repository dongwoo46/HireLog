import {
  TbAlertCircle,
  TbBulb,
  TbCpu,
  TbDiscount,
  TbExternalLink,
  TbEye,
  TbMessages,
  TbMountain,
  TbScale,
  TbShieldCheck,
  TbStars,
  TbTarget,
} from "react-icons/tb";
import { recordJobEvent } from "../../../hooks/useJobEvents";
import type { JobScreen } from "../../../types/jobCard";
import type { JobSummaryDetailView } from "../../../types/jobSummary";
import { CompanyInfoSection } from "../../CompanyInfoSection";
import { RecommendationDetail } from "../RecommendationDetail";
import { PostingText } from "../../PostingText";
import { AnalysisBlock as Block } from "./AnalysisBlock";

const PostingDocument = ({
  sections,
  techTags,
}: {
  sections: { title: string; text?: string | null }[];
  techTags: string[];
}) => (
  <article className="rounded-3xl border border-gray-100 bg-white px-6 py-8 sm:px-10">
    <div className="mx-auto max-w-3xl divide-y divide-gray-100">
      {techTags.length > 0 && (
        <div className="flex flex-wrap gap-2 pb-6">
          {techTags.map((tag) => (
            <span
              key={tag}
              className="rounded-lg bg-[#3FB6B2]/10 px-2.5 py-1 text-xs font-bold text-[#2ca9a1]"
            >
              {tag}
            </span>
          ))}
        </div>
      )}
      {sections
        .filter((section) => section.text)
        .map((section) => (
          <section key={section.title} className="py-9 first:pt-0 last:pb-0">
            <h3 className="mb-4 flex items-center gap-2.5 text-lg font-extrabold text-gray-900">
              <span aria-hidden className="h-5 w-1 rounded-full bg-[#3FB6B2]" />
              {section.title}
            </h3>
            <PostingText text={section.text!} title={section.title} />
          </section>
        ))}
    </div>
  </article>
);

const SectionDivider = ({ label }: { label: string }) => (
  <div className="flex items-center gap-3 pt-2">
    <span className="text-xs font-black uppercase tracking-widest text-gray-400">
      {label}
    </span>
    <div className="flex-1 border-t border-gray-100" />
  </div>
);

const techTagsOf = ({ techStackParsed, techStack }: JobSummaryDetailView) => {
  if (techStackParsed?.length) return techStackParsed;
  return (techStack ?? "")
    .split(/[,\n]/)
    .map((s) => s.trim())
    .filter(Boolean);
};

const hasAny = (values: (string | undefined)[]) => values.some(Boolean);

const hasStrategyOf = (jd: JobSummaryDetailView) =>
  hasAny([
    jd.idealCandidate,
    jd.mustHaveSignals,
    jd.considerations,
    jd.preparationFocus,
    jd.proofPointsAndMetrics,
    jd.transferableStrengthsAndGapPlan,
  ]);

const hasInterviewOf = (jd: JobSummaryDetailView) =>
  hasAny([jd.storyAngles, jd.insights, jd.questionsToAsk]);

/** LLM 없이 수집한 공고는 분석 항목이 모두 비고, summaryText 는 요약이 아니라 회사 소개 */
const sectionsOf = (jd: JobSummaryDetailView) => {
  const analyzed = hasStrategyOf(jd) || hasInterviewOf(jd);
  return [
    ...(analyzed ? [{ title: "요약", text: jd.summaryText }] : []),
    { title: "주요 업무", text: jd.responsibilities },
    { title: "자격 요건", text: jd.requiredQualifications },
    { title: "우대 사항", text: jd.preferredQualifications },
    { title: "채용 절차", text: jd.recruitmentProcess },
    { title: "혜택·복지", text: jd.benefits },
    { title: "그 밖의 안내", text: jd.additionalInfo },
    ...(analyzed ? [] : [{ title: "회사 소개", text: jd.summaryText }]),
  ];
};

const SourceLink = ({
  jd,
  screen,
}: {
  jd: JobSummaryDetailView;
  screen: JobScreen;
}) => (
  <a
    href={jd.sourceUrl}
    onClick={() =>
      recordJobEvent({ jobSummaryId: jd.id, kind: "SOURCE_OPENED", screen })
    }
    target="_blank"
    rel="noopener noreferrer"
    className="flex items-center gap-2 w-fit rounded-2xl border border-[#3FB6B2]/30 bg-[#3FB6B2]/5 px-4 py-2.5 text-sm font-bold text-[#3FB6B2] transition-all hover:bg-[#3FB6B2]/10 hover:border-[#3FB6B2]/50"
  >
    <TbExternalLink size={16} />
    원본 공고 보기
  </a>
);

const ContextBlocks = ({ jd }: { jd: JobSummaryDetailView }) => (
  <div className="grid gap-6 md:grid-cols-2">
    <Block
      title="기술 맥락"
      content={jd.technicalContext}
      icon={TbCpu}
      delay={400}
    />
    <Block
      title="핵심 도전과제"
      content={jd.keyChallenges}
      icon={TbMountain}
      delay={420}
    />
  </div>
);

const StrategyBlocks = ({ jd }: { jd: JobSummaryDetailView }) => (
  <>
    <SectionDivider label="지원 전략" />
    <div className="grid gap-6 md:grid-cols-2">
      <div className="col-span-1 md:col-span-2">
        <Block
          title="이상적인 후보자"
          content={jd.idealCandidate}
          icon={TbTarget}
          delay={440}
        />
      </div>
      <div className="col-span-1">
        <Block
          title="필수 신호"
          content={jd.mustHaveSignals}
          icon={TbShieldCheck}
          delay={460}
        />
      </div>
      <div className="col-span-1">
        <Block
          title="고려사항"
          content={jd.considerations}
          icon={TbAlertCircle}
          delay={480}
        />
      </div>
      <div className="col-span-1">
        <Block
          title="준비 포인트"
          content={jd.preparationFocus}
          icon={TbBulb}
          delay={500}
        />
      </div>
      <div className="col-span-1">
        <Block
          title="증명 포인트"
          content={jd.proofPointsAndMetrics}
          icon={TbDiscount}
          useProofMetricsLayout
          delay={520}
        />
      </div>
      <div className="col-span-1 md:col-span-2">
        <Block
          title="강점 및 보완점"
          content={jd.transferableStrengthsAndGapPlan}
          icon={TbScale}
          delay={540}
        />
      </div>
    </div>
  </>
);

const InterviewBlocks = ({ jd }: { jd: JobSummaryDetailView }) => (
  <>
    <SectionDivider label="면접 준비" />
    <div className="grid gap-6 md:grid-cols-2">
      <div className="col-span-1 md:col-span-2">
        <Block
          title="스토리 앵글"
          content={jd.storyAngles}
          icon={TbStars}
          delay={560}
        />
      </div>
      {jd.insights && (
        <div className="col-span-1 md:col-span-2">
          <Block
            title="인사이트"
            content={jd.insights}
            icon={TbEye}
            delay={580}
          />
        </div>
      )}
      <div className="col-span-1 md:col-span-2">
        <Block
          title="면접 질문"
          content={jd.questionsToAsk}
          icon={TbMessages}
          delay={600}
        />
      </div>
    </div>
  </>
);

/** 상세 본문. 상세 화면과 이어서 평가하기가 함께 씀 */
export const PostingDetail = ({
  jd,
  screen = "DETAIL",
}: {
  jd: JobSummaryDetailView;
  screen?: JobScreen;
}) => (
  <div className="space-y-6">
    {jd.sourceUrl && <SourceLink jd={jd} screen={screen} />}
    <CompanyInfoSection
      jobSummaryId={jd.id}
      opensInNewTab={screen === "RATING"}
    />
    <PostingDocument techTags={techTagsOf(jd)} sections={sectionsOf(jd)} />
    {/* 평가 화면에서는 숨김. 추천을 따라 별점을 매기지 않게 함 */}
    {screen === "DETAIL" && <RecommendationDetail jobSummaryId={jd.id} />}
    {hasAny([jd.technicalContext, jd.keyChallenges]) && (
      <ContextBlocks jd={jd} />
    )}
    {hasStrategyOf(jd) && <StrategyBlocks jd={jd} />}
    {hasInterviewOf(jd) && <InterviewBlocks jd={jd} />}
  </div>
);
