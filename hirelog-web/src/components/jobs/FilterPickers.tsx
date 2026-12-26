import type { ReactNode } from "react";
import { TbSearch } from "react-icons/tb";
import type { SearchOptionItem } from "../../services/jdSummaryService";

export const SearchableMultiPicker = ({
  placeholder,
  query,
  onQueryChange,
  selectedValues,
  options,
  loading,
  onToggle,
}: {
  placeholder: string;
  query: string;
  onQueryChange: (value: string) => void;
  selectedValues: string[];
  options: SearchOptionItem[];
  loading: boolean;
  onToggle: (name: string) => void;
}) => (
  <div className="space-y-3">
    <FilterInput
      placeholder={placeholder}
      value={query}
      onChange={onQueryChange}
    />

    <div className="max-h-28 overflow-y-auto rounded-lg border border-gray-100 bg-gray-50 p-2">
      {loading ? (
        <div className="px-2 py-1 text-xs text-gray-400">검색 중...</div>
      ) : options.length === 0 ? (
        <div className="px-2 py-1 text-xs text-gray-400">결과가 없습니다.</div>
      ) : (
        <div className="flex flex-wrap gap-2">
          {options.map((option) => {
            const selected = selectedValues.includes(option.name);
            return (
              <button
                key={option.id}
                type="button"
                onClick={() => onToggle(option.name)}
                className={`rounded-lg border px-3 py-1.5 text-xs font-semibold transition ${
                  selected
                    ? "border-[#3FB6B2] bg-[#3FB6B2]/10 text-[#2b8f8c]"
                    : "border-gray-200 bg-white text-gray-600 hover:border-[#3FB6B2]/40 hover:text-[#2b8f8c]"
                }`}
              >
                {option.name}
              </button>
            );
          })}
        </div>
      )}
    </div>

    {selectedValues.length > 0 && (
      <div className="flex flex-wrap gap-2">
        {selectedValues.map((value) => (
          <button
            key={value}
            type="button"
            onClick={() => onToggle(value)}
            className="rounded-lg border border-[#3FB6B2] bg-[#3FB6B2]/10 px-3 py-1 text-xs font-semibold text-[#2b8f8c]"
          >
            {value}
          </button>
        ))}
      </div>
    )}
  </div>
);

export const StaticMultiPicker = ({
  options,
  selectedValues,
  onToggle,
}: {
  options: ReadonlyArray<{ value: string; label: string }>;
  selectedValues: string[];
  onToggle: (value: string) => void;
}) => (
  <div className="space-y-3">
    <div className="flex flex-wrap gap-2">
      {options.map((option) => {
        const selected = selectedValues.includes(option.value);
        return (
          <button
            key={option.value}
            type="button"
            onClick={() => onToggle(option.value)}
            className={`rounded-lg border px-3 py-1.5 text-xs font-semibold transition ${
              selected
                ? "border-[#3FB6B2] bg-[#3FB6B2]/10 text-[#2b8f8c]"
                : "border-gray-200 bg-white text-gray-600 hover:border-[#3FB6B2]/40 hover:text-[#2b8f8c]"
            }`}
          >
            {option.label}
          </button>
        );
      })}
    </div>

    {selectedValues.length > 0 && (
      <div className="flex flex-wrap gap-2">
        {selectedValues.map((value) => {
          const label =
            options.find((option) => option.value === value)?.label || value;
          return (
            <button
              key={value}
              type="button"
              onClick={() => onToggle(value)}
              className="rounded-lg border border-[#3FB6B2] bg-[#3FB6B2]/10 px-3 py-1 text-xs font-semibold text-[#2b8f8c]"
            >
              {label}
            </button>
          );
        })}
      </div>
    )}
  </div>
);

export const FilterSection = ({
  title,
  icon,
  children,
}: {
  title: string;
  icon: ReactNode;
  children: ReactNode;
}) => (
  <div className="space-y-3">
    <h3 className="flex items-center gap-2 text-sm font-bold text-[#3FB6B2]">
      {icon}
      {title}
    </h3>
    {children}
  </div>
);

const FilterInput = ({
  placeholder,
  value,
  onChange,
}: {
  placeholder: string;
  value: string;
  onChange: (value: string) => void;
}) => (
  <div className="relative">
    <TbSearch
      className="absolute left-3 top-1/2 -translate-y-1/2 text-gray-400"
      size={16}
    />
    <input
      type="text"
      value={value}
      onChange={(e) => onChange(e.target.value)}
      placeholder={placeholder}
      className="w-full rounded-lg border border-gray-200 bg-white py-2.5 pl-10 pr-3 text-sm outline-none focus:border-[#3FB6B2]"
    />
  </div>
);
