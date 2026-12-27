import { useMutation } from "@tanstack/react-query";
import { isAxiosError } from "axios";
import { jobCardService } from "../../services/jobCardService";
import type {
  CurrentCompanyChoice,
  PensionWorkplaceSearch,
} from "../../types/comparison";

const MIN_NAME_LENGTH = 2;

/** 서버가 알려 준 이유(조회 실패, 요청 제한)가 있으면 그대로 */
const failureMessage = (error: unknown) =>
  (isAxiosError(error) && error.response?.data?.message) ||
  "국민연금에서 찾지 못했어요. 다시 눌러 주세요.";

interface Props {
  name: string;
  disabled: boolean;
  onChoose: (choice: CurrentCompanyChoice) => void;
}

const WorkplaceList = ({
  result,
  disabled,
  onChoose,
}: {
  result: PensionWorkplaceSearch;
  disabled: boolean;
  onChoose: (choice: CurrentCompanyChoice) => void;
}) => {
  if (result.tooMany || result.workplaces.length === 0) {
    return (
      <p className="text-xs text-gray-500">
        {result.tooMany
          ? "이름이 흔해요. 더 자세히 적어 주세요."
          : "가입 중인 사업장이 없어요. 법인 이름으로 다시 찾아 보세요."}
      </p>
    );
  }
  return (
    <ul className="max-h-64 max-w-sm space-y-1.5 overflow-y-auto">
      {result.workplaces.map((workplace) => (
        <li
          key={`${workplace.businessNo}-${workplace.name}-${workplace.address}`}
        >
          <button
            type="button"
            disabled={disabled}
            onClick={() => onChoose({ workplace })}
            className="w-full rounded-lg border border-gray-200 px-3 py-2 text-left hover:border-[#3FB6B2] disabled:opacity-50"
          >
            <span className="block text-sm font-semibold text-gray-900">
              {workplace.name}
            </span>
            <span className="block text-xs text-gray-500">
              {workplace.address} · 사업자번호 {workplace.businessNo}
            </span>
          </button>
        </li>
      ))}
    </ul>
  );
};

/** 모은 회사에 없을 때 국민연금 가입 사업장에서 고름. 하루 한도가 있어 눌렀을 때만 찾음 */
export const PensionWorkplaces = ({ name, disabled, onChoose }: Props) => {
  const search = useMutation({
    mutationFn: jobCardService.searchWorkplaces,
    onError: (error) => console.error("Failed to search workplaces", error),
  });
  // 검색어를 바꾸면 앞 결과를 감춤
  const isCurrent = search.variables === name;
  return (
    <div className="space-y-2">
      <button
        type="button"
        disabled={name.length < MIN_NAME_LENGTH || search.isPending}
        onClick={() => search.mutate(name)}
        className="min-h-11 rounded-xl border border-gray-200 px-4 text-sm font-semibold text-gray-700 disabled:opacity-50"
      >
        {search.isPending ? "찾는 중이에요" : "국민연금에서 찾기"}
      </button>
      {isCurrent && search.isError && (
        <p role="alert" className="text-xs text-red-600">
          {failureMessage(search.error)}
        </p>
      )}
      {isCurrent && search.data && (
        <WorkplaceList
          result={search.data}
          disabled={disabled}
          onChoose={onChoose}
        />
      )}
    </div>
  );
};
