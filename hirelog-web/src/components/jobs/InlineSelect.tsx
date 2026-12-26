import { TbChevronDown } from "react-icons/tb";

interface Props<T extends string> {
  label: string;
  allLabel: string;
  options: readonly { value: T; label: string }[];
  value?: T;
  onChange: (value?: T) => void;
}

/** 검색 줄 안에 테두리 없이 놓는 선택 상자. 첫 항목은 조건 없음 */
export const InlineSelect = <T extends string>({
  label,
  allLabel,
  options,
  value,
  onChange,
}: Props<T>) => (
  <div className="relative shrink-0">
    <select
      aria-label={label}
      value={value || ""}
      onChange={(e) => onChange((e.target.value as T) || undefined)}
      className="appearance-none bg-transparent text-gray-500 font-bold cursor-pointer outline-none pr-5 text-sm"
    >
      <option value="">{allLabel}</option>
      {options.map((option) => (
        <option key={option.value} value={option.value}>
          {option.label}
        </option>
      ))}
    </select>
    <TbChevronDown
      size={13}
      className="absolute right-0 top-1/2 -translate-y-1/2 text-gray-400 pointer-events-none"
    />
  </div>
);
