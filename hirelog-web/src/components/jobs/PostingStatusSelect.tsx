import type { PostingStatus } from "../../types/jobSummary";
import { InlineSelect } from "./InlineSelect";

const STATUSES = [
  { value: "OPEN", label: "모집 중" },
  { value: "CLOSED", label: "마감" },
] as const;

interface Props {
  value?: PostingStatus;
  onChange: (value?: PostingStatus) => void;
}

export const PostingStatusSelect = ({ value, onChange }: Props) => (
  <InlineSelect
    label="모집 상태"
    allLabel="전체 공고"
    options={STATUSES}
    value={value}
    onChange={onChange}
  />
);
