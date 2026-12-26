import type { CareerType } from "../../types/jobSummary";
import { InlineSelect } from "./InlineSelect";

const CAREERS = [
  { value: "NEW", label: "신입" },
  { value: "EXPERIENCED", label: "경력" },
  { value: "ANY", label: "무관" },
] as const;

interface Props {
  value?: CareerType;
  onChange: (value?: CareerType) => void;
}

export const CareerSelect = ({ value, onChange }: Props) => (
  <InlineSelect
    label="경력"
    allLabel="전체 경력"
    options={CAREERS}
    value={value}
    onChange={onChange}
  />
);
