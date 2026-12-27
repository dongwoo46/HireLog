import type { ReactNode } from "react";

interface Props {
  selected: boolean;
  onClick: () => void;
  children: ReactNode;
}

/** 눌러서 켜고 끄는 선택지 */
export const ToggleChip = ({ selected, onClick, children }: Props) => (
  <button
    type="button"
    aria-pressed={selected}
    onClick={onClick}
    className={`min-h-8 rounded-lg border px-2.5 py-1 text-xs font-semibold transition-colors ${
      selected
        ? "border-[#3FB6B2] bg-[#3FB6B2]/10 text-[#1f7f7b]"
        : "border-gray-200 bg-white text-gray-600 hover:border-[#3FB6B2]/60"
    }`}
  >
    {children}
  </button>
);
