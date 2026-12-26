import {
  HIRING_STAGE_LABELS,
  type HiringStage,
  type ReviewWriteReq,
} from "../../types/jobSummary";
import { STAGE_ORDER } from "./hiringStages";
import { DynamicStarSelector } from "./StarRating";

const AnonymousToggle = ({
  checked,
  onToggle,
}: {
  checked: boolean;
  onToggle: () => void;
}) => (
  <button
    type="button"
    onClick={onToggle}
    className={`flex h-[74px] items-center justify-between rounded-xl border px-4 transition ${
      checked ? "border-[#3FB6B2] bg-[#3FB6B2]/5" : "border-gray-200 bg-white"
    }`}
  >
    <div className="text-left">
      <p className="text-xs font-semibold text-gray-500">작성 방식</p>
      <p className="text-sm font-semibold text-gray-800">익명으로 작성</p>
    </div>
    <span
      className={`inline-flex h-6 w-11 items-center rounded-full p-1 transition ${
        checked ? "bg-[#3FB6B2]" : "bg-gray-300"
      }`}
    >
      <span
        className={`h-4 w-4 rounded-full bg-white transition ${checked ? "translate-x-5" : "translate-x-0"}`}
      />
    </span>
  </button>
);

const COMMENTS = [
  {
    key: "prosComment",
    label: "장점",
    color: "text-emerald-700",
    size: "min-h-[130px]",
    placeholder: "면접/전형에서 좋았던 점을 작성해 주세요. (최소 10자)",
  },
  {
    key: "consComment",
    label: "단점",
    color: "text-rose-700",
    size: "min-h-[90px]",
    placeholder: "아쉬웠던 점이나 단점을 작성해 주세요. (최소 10자)",
  },
  {
    key: "tip",
    label: "팁",
    color: "text-sky-700",
    size: "min-h-[90px]",
    placeholder: "면접 준비 팁을 입력해 주세요. (선택)",
  },
] as const;

/** 리뷰 작성과 관리자 수정이 함께 쓰는 입력 칸 */
export const ReviewFormFields = ({
  form,
  onChange,
}: {
  form: ReviewWriteReq;
  onChange: (value: ReviewWriteReq) => void;
}) => (
  <div className="space-y-4">
    <div className="grid gap-4 md:grid-cols-2">
      <label className="space-y-2">
        <span className="text-xs font-semibold text-gray-500">채용 단계</span>
        <select
          value={form.hiringStage}
          onChange={(e) =>
            onChange({ ...form, hiringStage: e.target.value as HiringStage })
          }
          className="w-full rounded-xl border border-gray-200 px-3 py-2 text-sm"
        >
          {STAGE_ORDER.map((stage) => (
            <option key={stage} value={stage}>
              {HIRING_STAGE_LABELS[stage]}
            </option>
          ))}
        </select>
      </label>
      <AnonymousToggle
        checked={form.anonymous}
        onToggle={() => onChange({ ...form, anonymous: !form.anonymous })}
      />
    </div>

    <div className="grid gap-4 md:grid-cols-2">
      <DynamicStarSelector
        label="난이도"
        value={form.difficultyRating}
        onChange={(value) => onChange({ ...form, difficultyRating: value })}
      />
      <DynamicStarSelector
        label="만족도"
        value={form.satisfactionRating}
        onChange={(value) => onChange({ ...form, satisfactionRating: value })}
      />
    </div>

    {COMMENTS.map(({ key, label, color, size, placeholder }) => (
      <label key={key} className="block">
        <span className={`mb-1 block text-xs font-semibold ${color}`}>
          {label}
        </span>
        <textarea
          value={form[key] || ""}
          onChange={(e) => onChange({ ...form, [key]: e.target.value })}
          className={`${size} w-full rounded-xl border border-gray-200 p-4 text-sm`}
          placeholder={placeholder}
        />
      </label>
    ))}
  </div>
);
