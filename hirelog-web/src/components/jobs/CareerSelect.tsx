import { TbChevronDown } from "react-icons/tb";
import type { CareerType } from "../../types/jobSummary";

interface Props {
  value?: CareerType;
  onChange: (value?: CareerType) => void;
}

export const CareerSelect = ({ value, onChange }: Props) => (
  <div className="relative shrink-0">
    <select
      value={value || ""}
      onChange={(e) => onChange((e.target.value as CareerType) || undefined)}
      className="appearance-none bg-transparent text-gray-500 font-bold cursor-pointer outline-none pr-5 text-sm"
    >
      <option value="">전체 경력</option>
      <option value="NEW">신입</option>
      <option value="EXPERIENCED">경력</option>
      <option value="ANY">무관</option>
    </select>
    <TbChevronDown
      size={13}
      className="absolute right-0 top-1/2 -translate-y-1/2 text-gray-400 pointer-events-none"
    />
  </div>
);
