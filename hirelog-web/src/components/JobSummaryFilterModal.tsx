import { useEffect, useState } from "react";
import { useSearchPickers } from "../hooks/useSearchPickers";
import type { JobSummarySearchReq } from "../types/jobSummary";
import {
  applySelection,
  isDateRangeInvalid,
  selectionOf,
  toggleFilter,
  type FilterListKey,
} from "../utils/jobSearchFilter";
import { Modal } from "./common/Modal";
import {
  CompanyFields,
  CreatedAtField,
  SearchPickerFields,
} from "./jobs/FilterFields";
import { FilterSort } from "./jobs/FilterSort";

interface JobSummaryFilterModalProps {
  isOpen: boolean;
  onClose: () => void;
  filters: JobSummarySearchReq;
  onApply: (filters: JobSummarySearchReq) => void;
  onReset: () => void;
}

export const JobSummaryFilterModal = ({
  isOpen,
  onClose,
  filters,
  onApply,
  onReset,
}: JobSummaryFilterModalProps) => {
  const [localFilters, setLocalFilters] =
    useState<JobSummarySearchReq>(filters);
  const pickers = useSearchPickers(isOpen);
  const { clearQueries } = pickers;
  const selected = selectionOf(localFilters);
  const isInvalid = isDateRangeInvalid(localFilters);

  useEffect(() => {
    if (!isOpen) return;
    setLocalFilters(filters);
    clearQueries();
  }, [isOpen, filters, clearQueries]);

  const update = (changed: JobSummarySearchReq) =>
    setLocalFilters((prev) => ({ ...prev, ...changed }));
  const toggle = (key: FilterListKey, value: string) =>
    setLocalFilters((prev) => toggleFilter(prev, key, value));

  const handleApply = () => {
    if (isInvalid) return;
    onApply(applySelection(localFilters));
    onClose();
  };

  const handleReset = () => {
    onReset();
    setLocalFilters({
      keyword: localFilters.keyword,
      careerType: localFilters.careerType,
      sortBy: "CREATED_AT_DESC",
    });
    clearQueries();
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="상세 필터 설정"
      maxWidth="max-w-5xl"
    >
      <div className="grid grid-cols-1 gap-6 md:grid-cols-2">
        <SearchPickerFields
          pickers={pickers}
          selected={selected}
          onToggle={toggle}
        />
        <CompanyFields selected={selected} onToggle={toggle} />
        <CreatedAtField filters={localFilters} onChange={update} />
      </div>

      <div className="mt-8 border-t border-gray-100 pt-5">
        <FilterSort
          sortBy={localFilters.sortBy}
          onChange={(sortBy) => update({ sortBy })}
        />

        <div className="mt-3 grid grid-cols-2 gap-2 sm:mt-4 sm:flex sm:items-center sm:justify-end">
          <button
            type="button"
            onClick={handleReset}
            className="h-10 rounded-lg border border-gray-200 px-3 text-sm font-semibold text-gray-600 transition hover:bg-gray-50 sm:px-4"
          >
            필터 초기화
          </button>
          <button
            type="button"
            onClick={handleApply}
            disabled={isInvalid}
            className="h-10 rounded-lg bg-[#4CDFD5] px-3 text-sm font-semibold text-white transition hover:bg-[#3CCFC5] disabled:cursor-not-allowed disabled:opacity-50 sm:px-4"
          >
            필터 적용
          </button>
        </div>
      </div>
    </Modal>
  );
};
