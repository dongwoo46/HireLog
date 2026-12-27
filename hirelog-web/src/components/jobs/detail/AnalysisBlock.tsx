import type { ElementType } from "react";
import { PostingText } from "../../PostingText";

const highlightKeywords = (text: string) => {
  const keywords = [
    "Python",
    "TypeScript",
    "JavaScript",
    "Java",
    "Spring",
    "React",
    "Vue",
    "Node.js",
    "Go",
    "C++",
    "AWS",
    "GCP",
    "Docker",
    "Kubernetes",
    "CI/CD",
    "Git",
    "SQL",
    "NoSQL",
    "RDBMS",
    "RESTful",
    "API",
    "AI",
    "데이터",
    "플랫폼",
    "인프라",
    "파이프라인",
    "백엔드",
    "프론트엔드",
    "풀스택",
    "아키텍처",
    "글로벌",
  ];

  const escapeRegex = (value: string) =>
    value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const joined = keywords.map(escapeRegex).join("|");
  const tokenRegex = new RegExp(`(${joined})`, "gi");
  const isAsciiWordChar = (char: string) => /[A-Za-z0-9_]/.test(char);

  const parts: Array<{ value: string; highlighted: boolean }> = [];
  let lastIndex = 0;

  for (const match of text.matchAll(tokenRegex)) {
    const value = match[0];
    const start = match.index ?? 0;
    const end = start + value.length;
    const prev = start > 0 ? text[start - 1] : "";
    const next = end < text.length ? text[end] : "";

    // Prevent false positives like 'tailwind' -> 'ai'.
    if (isAsciiWordChar(prev) || isAsciiWordChar(next)) {
      continue;
    }

    if (start > lastIndex) {
      parts.push({ value: text.slice(lastIndex, start), highlighted: false });
    }
    parts.push({ value, highlighted: true });
    lastIndex = end;
  }

  if (lastIndex < text.length) {
    parts.push({ value: text.slice(lastIndex), highlighted: false });
  }

  if (parts.length === 0) return <>{text}</>;

  return (
    <>
      {parts.map((part, i) =>
        part.highlighted ? (
          <span
            key={i}
            className="inline-block px-1.5 py-0.5 mx-0.5 -my-0.5 align-baseline text-[13px] font-extrabold text-[#3FB6B2] bg-[#3FB6B2]/10 rounded-md shadow-sm ring-1 ring-[#3FB6B2]/20"
          >
            {part.value}
          </span>
        ) : (
          part.value
        ),
      )}
    </>
  );
};

type ProofSection = "proof" | "metric";

interface ProofLine {
  section: ProofSection | null;
  value: string;
}

const sectionOf = (label: string): ProofSection | null => {
  if (/지표|metric/i.test(label)) return "metric";
  return /증명|증거|proof/i.test(label) ? "proof" : null;
};

// «[지표] 값», «지표: 값», 제목만 있는 줄의 순서로 봄
const HEADINGS = [
  /^\[(.*?)\]\s*(.*)$/,
  /^(증명|증거|proof|지표|metric|metrics)\s*[:：]\s*(.+)$/i,
  /^(증명|증거|proof|지표|metric|metrics)\s*[:：]?()$/i,
];

const proofLineOf = (line: string): ProofLine => {
  for (const heading of HEADINGS) {
    const matched = line.match(heading);
    const section = matched && sectionOf(matched[1]);
    if (section) return { section, value: matched[2].trim() };
  }
  return { section: null, value: line };
};

const parseProofMetricsSections = (content: string) => {
  const lines = content
    .split("\n")
    .map((line) => line.trim().replace(/^[-•*]\s*/, ""))
    .filter((line) => line.length > 0);

  const proofs: string[] = [];
  const metrics: string[] = [];
  let currentSection: ProofSection = "proof";

  for (const line of lines) {
    const { section, value } = proofLineOf(line);
    currentSection = section ?? currentSection;
    if (value) (currentSection === "metric" ? metrics : proofs).push(value);
  }

  return { proofs, metrics };
};

const ProofList = ({ title, items }: { title: string; items: string[] }) =>
  items.length > 0 && (
    <div className="rounded-2xl bg-gray-50/80 p-4">
      <div className="mb-2 text-sm font-extrabold text-gray-800">- {title}</div>
      <ul className="space-y-2 pl-4">
        {items.map((item, idx) => (
          <li
            key={idx}
            className="text-[15px] leading-[1.6] text-gray-600 font-medium break-keep"
          >
            <span className="mr-1.5 text-[#3FB6B2]">-</span>
            {highlightKeywords(item)}
          </li>
        ))}
      </ul>
    </div>
  );

const BulletList = ({ lines }: { lines: string[] }) => (
  <ul className="space-y-4">
    {lines.map((line, idx) => {
      const cleanLine = line.replace(/^[-•*]\s*/, "").trim();
      if (!cleanLine) return null;

      return (
        <li
          key={idx}
          className="flex items-start gap-3.5 rounded-xl px-2 py-2 transition-colors hover:bg-gray-50/80 -mx-2"
        >
          <span className="mt-2.5 flex h-1.5 w-1.5 shrink-0 items-center justify-center rounded-full bg-[#3FB6B2]/40 ring-4 ring-[#3FB6B2]/10 transition-all duration-300 group-hover:bg-[#3FB6B2] group-hover:ring-[#3FB6B2]/20" />
          <div className="text-[15px] leading-[1.6] text-gray-600 font-medium break-keep">
            {highlightKeywords(cleanLine)}
          </div>
        </li>
      );
    })}
  </ul>
);

/** 증명과 지표로 못 나누면 줄 목록으로 */
const ProofMetrics = ({ content }: { content: string }) => {
  const { proofs, metrics } = parseProofMetricsSections(content);
  const lines = content.split("\n").filter((line) => line.trim() !== "");
  return (
    <div className="grow space-y-4">
      <ProofList title="증명" items={proofs} />
      <ProofList title="지표" items={metrics} />
      {proofs.length === 0 && metrics.length === 0 && (
        <BulletList lines={lines} />
      )}
    </div>
  );
};

export const AnalysisBlock = ({
  title,
  content,
  icon: Icon,
  useProofMetricsLayout = false,
  delay = 0,
}: {
  title: string;
  content?: string | null;
  icon?: ElementType;
  useProofMetricsLayout?: boolean;
  delay?: number;
}) => {
  if (!content) return null;

  return (
    <div
      className="group flex flex-col h-full rounded-3xl border border-gray-100 bg-white p-7 shadow-[0_4px_20px_-4px_rgba(0,0,0,0.05)] transition-all duration-300 hover:-translate-y-1 hover:border-[#3FB6B2]/40 hover:shadow-[0_8px_30px_-4px_rgba(63,182,178,0.15)] overflow-hidden relative"
      style={{
        animationDelay: `${delay}ms`,
        animationFillMode: "both",
        animationName: "fadeUp",
        animationDuration: "0.6s",
      }}
    >
      <div className="absolute top-0 left-0 w-full h-1 bg-gradient-to-r from-[#3FB6B2] to-[#6EC8A7] opacity-0 group-hover:opacity-100 transition-opacity duration-300"></div>

      <div className="mb-5 flex items-center gap-3 text-xl font-bold text-gray-800">
        {Icon && (
          <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl bg-gradient-to-br from-[#3FB6B2]/10 to-[#6EC8A7]/10 text-2xl text-[#3FB6B2] transition-all duration-300 group-hover:scale-110 group-hover:bg-[#3FB6B2] group-hover:text-white group-hover:shadow-md">
            <Icon />
          </div>
        )}
        {title}
      </div>
      {useProofMetricsLayout ? (
        <ProofMetrics content={content} />
      ) : (
        <div className="grow">
          <PostingText text={content} />
        </div>
      )}
      <style>{`
        @keyframes fadeUp {
          from { opacity: 0; transform: translateY(20px); }
          to { opacity: 1; transform: translateY(0); }
        }
      `}</style>
    </div>
  );
};
