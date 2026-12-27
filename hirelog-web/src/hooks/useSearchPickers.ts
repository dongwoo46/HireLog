import { useEffect, useState } from "react";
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

/** search 는 그릴 때마다 바뀌지 않는 함수여야 함 */
export const useSearchPicker = (
  search: SearchOptions,
  label: string,
): SearchPicker => {
  const [query, setQuery] = useState("");
  const [options, setOptions] = useState<SearchOptionItem[]>([]);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    const timer = setTimeout(async () => {
      try {
        setLoading(true);
        setOptions(await search(query || undefined));
      } catch (error) {
        console.error(error);
        toast.error(`${label} 목록을 불러오지 못했어요.`, {
          toastId: `filter-${label}`,
        });
        setOptions([]);
      } finally {
        setLoading(false);
      }
    }, SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  }, [query, search, label]);

  return { query, setQuery, options, loading };
};

/** 필터의 검색 목록 */
export const useSearchPickers = () => ({
  position: useSearchPicker(jdSummaryService.searchPositions, "직무"),
  techStack: useSearchPicker(jdSummaryService.searchTechStacks, "기술"),
});
