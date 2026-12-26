import { useEffect, useState } from "react";

const STORAGE_KEY = "recent_keywords";
const MAX_KEYWORDS = 5;

export const useRecentKeywords = () => {
  const [keywords, setKeywords] = useState<string[]>([]);

  useEffect(() => {
    const stored = localStorage.getItem(STORAGE_KEY);
    if (stored) setKeywords(JSON.parse(stored));
  }, []);

  const store = (next: string[]) => {
    setKeywords(next);
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
  };

  const add = (keyword: string) => {
    const trimmed = keyword.trim();
    if (!trimmed) return;
    const others = keywords.filter((item) => item !== trimmed);
    store([trimmed, ...others].slice(0, MAX_KEYWORDS));
  };

  const remove = (keyword: string) =>
    store(keywords.filter((item) => item !== keyword));

  const clear = () => {
    setKeywords([]);
    localStorage.removeItem(STORAGE_KEY);
  };

  return { keywords, add, remove, clear };
};
