import { TbClock, TbX } from "react-icons/tb";

interface Props {
  keywords: string[];
  onSelect: (keyword: string) => void;
  onRemove: (keyword: string) => void;
  onClear: () => void;
}

export const RecentKeywords = ({
  keywords,
  onSelect,
  onRemove,
  onClear,
}: Props) => (
  <div className="mt-4 pt-3 border-t border-gray-100">
    <div className="flex justify-between items-center mb-2">
      <div className="flex items-center gap-2 text-xs text-gray-400 font-semibold">
        <TbClock size={14} />
        최근 검색어
      </div>
      <button
        type="button"
        onClick={onClear}
        className="text-xs text-gray-400 hover:text-rose-400 transition"
      >
        전체삭제
      </button>
    </div>

    <div className="flex flex-wrap gap-2">
      {keywords.map((keyword, idx) => (
        <div
          key={idx}
          className="group flex items-center gap-1 px-3 py-1 bg-gray-100 text-gray-600 text-xs font-semibold rounded-full hover:bg-[#4CDFD5]/10 hover:text-[#4CDFD5] transition"
        >
          <button type="button" onClick={() => onSelect(keyword)}>
            {keyword}
          </button>

          <button
            type="button"
            onClick={() => onRemove(keyword)}
            className="opacity-0 group-hover:opacity-100 transition text-gray-400 hover:text-rose-400"
          >
            <TbX size={12} />
          </button>
        </div>
      ))}
    </div>
  </div>
);
