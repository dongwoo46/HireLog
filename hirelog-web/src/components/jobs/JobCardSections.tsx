import type { JobSummaryView } from "../../types/jobSummary";
import { isKnownValue, positionLabelOf } from "../../types/jobSummary";
import { metricOrigin } from "../../utils/companyInfo";
import {
  careerLabel,
  companyFacts,
  firstSentence,
  judgementLines,
  type Tone,
} from "../../utils/jobCard";
import { DOMAIN_LABELS } from "./domainLabels";

interface Props {
  summary: JobSummaryView;
}

const MAX_TECHS = 6;

const TONE_STYLES: Record<Tone, string> = {
  good: "text-[#1f7f7b]",
  bad: "text-rose-700",
  plain: "text-gray-600",
};

/** 어떤 회사인지 한 줄과 도메인. 회사 소개가 없으면 공고 소개의 첫 문장 */
export const CompanyIntro = ({ summary }: Props) => {
  const intro = summary.company?.intro || firstSentence(summary.summaryText);
  const domain = [summary.company?.domain, summary.companyDomain].find((item) =>
    isKnownValue(item ?? undefined),
  );
  return (
    <>
      {intro && (
        <p className="line-clamp-2 text-[13px] leading-snug text-gray-700">
          {intro}
        </p>
      )}
      {domain && (
        <span className="w-fit rounded-md bg-indigo-50 px-2 py-0.5 text-xs font-bold text-indigo-700">
          {DOMAIN_LABELS[domain] ?? domain}
        </span>
      )}
    </>
  );
};

export const PostingMeta = ({ summary }: Props) => {
  const items = [
    summary.positionName && positionLabelOf(summary.positionName),
    careerLabel(summary),
    summary.location,
    summary.isRemote && "원격 가능",
  ].filter(Boolean);
  return <p className="text-[13px] text-gray-700">{items.join(" · ")}</p>;
};

/** 내가 쓰는 기술을 앞에 두고 색을 다르게 보임 */
export const TechList = ({ summary }: Props) => {
  const techs = summary.techStackParsed ?? [];
  if (techs.length === 0) return null;
  const mine = new Set(summary.judgement?.matchedSkills);
  const sorted = [
    ...techs.filter((tech) => mine.has(tech)),
    ...techs.filter((tech) => !mine.has(tech)),
  ];
  const rest = sorted.length - MAX_TECHS;
  return (
    <ul className="flex flex-wrap gap-1.5 text-xs">
      {sorted.slice(0, MAX_TECHS).map((tech) => (
        <li
          key={tech}
          className={`rounded-md px-1.5 py-0.5 ${mine.has(tech) ? "bg-[#3FB6B2]/15 font-semibold text-[#1f7f7b]" : "bg-gray-100 text-gray-600"}`}
        >
          {tech}
        </li>
      ))}
      {rest > 0 && <li className="py-0.5 text-gray-500">+{rest}</li>}
    </ul>
  );
};

export const PreviewLines = ({
  title,
  lines = [],
}: {
  title: string;
  lines?: string[];
}) =>
  lines.length > 0 && (
    <div className="text-[13px] leading-relaxed">
      <p className="text-xs font-semibold text-gray-500">{title}</p>
      <ul className="text-gray-700">
        {lines.map((line, index) => (
          <li
            key={index}
            className="truncate before:mr-1.5 before:text-gray-400 before:content-['·']"
          >
            {line}
          </li>
        ))}
      </ul>
    </div>
  );

export const CompanyFacts = ({ summary }: Props) => {
  const facts = summary.company ? companyFacts(summary.company) : [];
  if (facts.length === 0) {
    return (
      <p className="rounded-lg bg-gray-50 px-3 py-2 text-xs text-gray-500">
        회사 정보를 아직 모으지 못했어요.
      </p>
    );
  }
  return (
    <dl className="grid grid-cols-2 gap-x-2 gap-y-1.5 sm:grid-cols-4 rounded-lg bg-gray-50 px-3 py-2">
      {facts.map(({ label, value, metric }) => (
        <div key={label} title={metricOrigin(metric)}>
          <dt className="text-[11px] text-gray-500">{label}</dt>
          <dd className="text-[13px] font-bold text-gray-900">{value}</dd>
        </div>
      ))}
    </dl>
  );
};

/** 나와 맞는지, 원하는 회사인지, 지금보다 나은지의 근거 */
export const JudgementLines = ({ summary }: Props) => {
  const lines = judgementLines(summary);
  if (lines.length === 0) return null;
  return (
    <dl className="space-y-1 text-xs">
      {lines.map(({ question, notes }) => (
        <div key={question} className="flex gap-2">
          <dt className="w-[5.5rem] shrink-0 text-gray-500">{question}</dt>
          <dd className="flex min-w-0 flex-wrap gap-x-2.5 gap-y-0.5 font-semibold">
            {notes.map(({ text, tone }) => (
              <span key={text} className={TONE_STYLES[tone]}>
                {text}
              </span>
            ))}
          </dd>
        </div>
      ))}
    </dl>
  );
};
