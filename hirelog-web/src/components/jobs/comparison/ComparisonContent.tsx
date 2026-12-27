import { Link } from "react-router-dom";
import type { JobComparisonView } from "../../../types/comparison";
import { comparisonRows, gainsOf } from "../../../utils/comparison";
import { ESTIMATE_NOTE, hasEstimate } from "../../../utils/companyInfo";
import type { Tone } from "../../../utils/jobCard";
import { ComparisonTable } from "./ComparisonTable";

const CHIP = "rounded-lg border px-2.5 py-1 text-xs font-semibold";

const Chips = ({
  title,
  items,
  tone,
}: {
  title: string;
  items: string[];
  tone: Tone;
}) =>
  items.length > 0 && (
    <div>
      <p className="mb-1.5 text-xs text-gray-500">{title}</p>
      <div className="flex flex-wrap gap-1.5">
        {items.map((item) => (
          <span
            key={item}
            className={`${CHIP} ${tone === "good" ? "border-[#3FB6B2]/50 bg-[#3FB6B2]/10 text-[#1f7f7b]" : "border-gray-200 text-gray-600"}`}
          >
            {item}
          </span>
        ))}
      </div>
    </div>
  );

const Gains = ({ view }: { view: JobComparisonView }) => {
  const { fresh, newSkills, current } = gainsOf(view);
  const scale = view.scaleSentences;
  if (!fresh.length && !newSkills.length && !current.length && !scale.length)
    return null;
  return (
    <section className="space-y-4">
      {fresh.length > 0 && (
        <div>
          <h4 className="mb-2 text-sm font-bold text-gray-900">
            옮기면 새로 해 볼 수 있는 것
          </h4>
          <ul className="space-y-2">
            {fresh.map(({ practice, label, sentence }) => (
              <li key={practice} className="text-sm">
                <b className="text-gray-900">{label}</b>
                <q className="block text-gray-600">{sentence}</q>
              </li>
            ))}
          </ul>
        </div>
      )}
      <Chips title="새로 쓰게 될 기술" items={newSkills} tone="good" />
      <Chips title="지금도 쓰거나 하는 것" items={current} tone="plain" />
      {scale.length > 0 && (
        <div>
          <p className="mb-1.5 text-xs text-gray-500">이용자 규모</p>
          {scale.map((sentence) => (
            <q key={sentence} className="block text-sm text-gray-600">
              {sentence}
            </q>
          ))}
        </div>
      )}
      <p className="text-xs text-gray-500">
        공고에 적힌 말로만 찾았어요. 안 적힌 것은 알 수 없어요.
      </p>
    </section>
  );
};

/** 우리 회사가 없거나 아직 모으는 중일 때의 안내 */
const MineNotice = ({ view }: { view: JobComparisonView }) => {
  if (view.notFound) {
    return (
      <p className="rounded-xl bg-gray-50 p-3 text-sm text-gray-600">
        우리 회사의 값을 찾지 못했어요.{" "}
        <Link to="/profile" className="font-semibold text-[#1f7f7b] underline">
          이유 확인하기
        </Link>
      </p>
    );
  }
  if (view.mine && !view.waiting) return null;
  if (view.waiting) {
    return (
      <p className="rounded-xl bg-gray-50 p-3 text-sm text-gray-600">
        등록한 우리 회사 정보를 아직 모으는 중이에요.
      </p>
    );
  }
  return (
    <p className="rounded-xl bg-gray-50 p-3 text-sm text-gray-600">
      우리 회사를 등록하면 비교해 드려요.{" "}
      <Link to="/profile" className="font-semibold text-[#1f7f7b] underline">
        등록하러 가기
      </Link>
    </p>
  );
};

export const ComparisonContent = ({ view }: { view: JobComparisonView }) => {
  const rows = comparisonRows(view);
  const metrics = [
    ...(view.mine?.metrics ?? []),
    ...(view.theirs?.metrics ?? []),
  ];
  return (
    <div className="space-y-6">
      <MineNotice view={view} />
      {!view.theirs && (
        <p className="text-sm text-gray-500">
          이 공고의 회사 정보는 아직 모으지 못했어요.
        </p>
      )}
      {rows.length > 0 && (
        <ComparisonTable
          rows={rows}
          theirName={view.theirs?.name ?? "이 회사"}
        />
      )}
      {hasEstimate(metrics) && (
        <p className="text-xs text-gray-500">{ESTIMATE_NOTE}</p>
      )}
      <Gains view={view} />
    </div>
  );
};
