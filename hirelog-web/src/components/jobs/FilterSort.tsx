import type { ReactNode } from "react";

const SORTS = [
  { value: "CREATED_AT_DESC", label: "최신순" },
  { value: "CREATED_AT_ASC", label: "오래된순" },
  { value: "SAVE_COUNT_DESC", label: "북마크순" },
];

interface Props {
  sortBy?: string;
  onChange: (sortBy: string) => void;
}

export const FilterSort = ({ sortBy, onChange }: Props) => (
  <div className="grid grid-cols-3 gap-2 sm:flex sm:flex-wrap sm:gap-3">
    {SORTS.map(({ value, label }) => (
      <SortButton
        key={value}
        active={sortBy === value}
        onClick={() => onChange(value)}
        mobileLabel={label}
      >
        {label}
      </SortButton>
    ))}
  </div>
);

const SortButton = ({
  active,
  onClick,
  mobileLabel,
  children,
}: {
  active: boolean;
  onClick: () => void;
  mobileLabel?: string;
  children: ReactNode;
}) => (
  <button
    type="button"
    onClick={onClick}
    className={`inline-flex h-10 w-full items-center justify-center whitespace-nowrap rounded-lg px-2 text-[11px] font-semibold leading-tight transition sm:h-auto sm:w-auto sm:px-4 sm:py-2 sm:text-sm sm:leading-normal ${
      active
        ? "bg-[#3FB6B2] text-white"
        : "bg-gray-100 text-gray-600 hover:bg-gray-200"
    }`}
  >
    {mobileLabel ? (
      <>
        <span className="sm:hidden">{mobileLabel}</span>
        <span className="hidden sm:inline">{children}</span>
      </>
    ) : (
      children
    )}
  </button>
);
