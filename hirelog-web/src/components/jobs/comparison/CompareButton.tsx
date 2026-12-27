import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { jobCardService } from "../../../services/jobCardService";
import { Modal } from "../../common/Modal";
import { ComparisonContent } from "./ComparisonContent";

/** 창을 열 때 읽음. 상세와 나눠 비교가 실패해도 본문은 그대로 */
const ComparisonLoader = ({ jobSummaryId }: { jobSummaryId: number }) => {
  const { data, isError, refetch } = useQuery({
    queryKey: ["job-comparison", jobSummaryId],
    queryFn: () => jobCardService.getComparison(jobSummaryId),
    // 앱 기본값이 다시 읽지 않음. 우리 회사를 바꾼 뒤에도 새 값이 보여야 함
    refetchOnMount: "always",
  });
  if (isError) {
    return (
      <p className="text-sm text-gray-500">
        비교를 불러오지 못했어요.{" "}
        <button
          type="button"
          onClick={() => void refetch()}
          className="font-semibold text-[#1f7f7b] underline"
        >
          다시 시도
        </button>
      </p>
    );
  }
  if (!data) {
    return <p className="text-sm text-gray-500">비교하는 중이에요.</p>;
  }
  return <ComparisonContent view={data} />;
};

export const CompareButton = ({
  jobSummaryId,
  label = "우리 회사와 비교",
  className = "",
}: {
  jobSummaryId: number;
  label?: string;
  className?: string;
}) => {
  const [isOpen, setIsOpen] = useState(false);
  return (
    <>
      <button
        type="button"
        onClick={() => setIsOpen(true)}
        className={`min-h-11 rounded-xl border border-[#3FB6B2] px-4 text-sm font-bold text-[#1f7f7b] ${className}`}
      >
        {label}
      </button>
      <Modal
        isOpen={isOpen}
        onClose={() => setIsOpen(false)}
        title="우리 회사와 비교"
        maxWidth="max-w-3xl"
        fullOnMobile
      >
        {isOpen && <ComparisonLoader jobSummaryId={jobSummaryId} />}
      </Modal>
    </>
  );
};
