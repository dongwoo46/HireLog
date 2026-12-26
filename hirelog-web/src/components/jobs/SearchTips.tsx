import { TbInfoCircle } from "react-icons/tb";

export const SearchTips = () => (
  <div className="relative group shrink-0">
    <TbInfoCircle
      size={18}
      className="text-gray-400 hover:text-[#4CDFD5] cursor-pointer"
    />
    <div className="absolute right-0 top-8 w-64 bg-white border border-gray-100 shadow-xl rounded-xl p-4 text-xs text-gray-600 leading-relaxed pointer-events-none opacity-0 group-hover:opacity-100 transition-all duration-200 z-50">
      <div className="font-bold text-[#4CDFD5] mb-2">검색 팁</div>
      <ul className="space-y-1">
        <li>• 기업명: 네이버, 카카오</li>
        <li>• 포지션: 프론트엔드, 백엔드</li>
        <li>• 기술스택: React, Spring</li>
        <li>• 복합 검색 가능 (예: 네이버 React)</li>
      </ul>
    </div>
  </div>
);
