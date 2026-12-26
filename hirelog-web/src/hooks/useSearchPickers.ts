import { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import {
  jdSummaryService,
  type SearchOptionItem,
} from "../services/jdSummaryService";

const SEARCH_DELAY_MS = 250;

export interface SearchPicker {
  query: string;
  setQuery: (value: string) => void;
  options: SearchOptionItem[];
  loading: boolean;
}

type SearchOptions = (name?: string) => Promise<SearchOptionItem[]>;

const useSearchPicker = (
  isOpen: boolean,
  search: SearchOptions,
  label: string,
): SearchPicker => {
  const [query, setQuery] = useState("");
  const [options, setOptions] = useState<SearchOptionItem[]>([]);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!isOpen) return;
    const timer = setTimeout(async () => {
      try {
        setLoading(true);
        setOptions(await search(query || undefined));
      } catch (error) {
        console.error(error);
        toast.error(`${label} 목록을 불러오지 못했습니다.`, {
          toastId: `filter-${label}`,
        });
        setOptions([]);
      } finally {
        setLoading(false);
      }
    }, SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  }, [isOpen, query, search, label]);

  return { query, setQuery, options, loading };
};

/** 필터 창의 검색 목록 4개 */
export const useSearchPickers = (isOpen: boolean) => {
  const brand = useSearchPicker(
    isOpen,
    jdSummaryService.searchBrands,
    "브랜드",
  );
  const category = useSearchPicker(
    isOpen,
    jdSummaryService.searchCategories,
    "직무 카테고리",
  );
  const position = useSearchPicker(
    isOpen,
    jdSummaryService.searchPositions,
    "포지션",
  );
  const techStack = useSearchPicker(
    isOpen,
    jdSummaryService.searchTechStacks,
    "기술 스택",
  );

  const setBrandQuery = brand.setQuery;
  const setCategoryQuery = category.setQuery;
  const setPositionQuery = position.setQuery;
  const setTechStackQuery = techStack.setQuery;
  const clearQueries = useCallback(() => {
    setBrandQuery("");
    setCategoryQuery("");
    setPositionQuery("");
    setTechStackQuery("");
  }, [setBrandQuery, setCategoryQuery, setPositionQuery, setTechStackQuery]);

  return { brand, category, position, techStack, clearQueries };
};
