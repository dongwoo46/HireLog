import type {
  CompanyDataSource,
  CurrentCompanySourceView,
  CurrentCompanyView,
} from "../../types/comparison";
import { sourceEmptyMessage, type GovSource } from "../../utils/companyInfo";

const SOURCE_NAMES: Record<CompanyDataSource, string> = {
  WANTED: "원티드",
  NPS: "국민연금",
  FSC: "금융위",
  DART: "전자공시",
  VENTURE: "벤처기업명단",
};

const STATUS_NAMES: Record<CurrentCompanySourceView["status"], string> = {
  PENDING: "기다리는 중",
  FETCHED: "모았어요",
  NO_MATCH: "확인 못 함",
  FAILED: "다시 시도 예정",
};

/** 확인 못 한 정부 출처의 이유 */
const Reason = ({
  item: { source, status, reason },
}: {
  item: CurrentCompanySourceView;
}) =>
  status === "NO_MATCH" && source !== "WANTED" ? (
    <p className="text-xs text-gray-500">
      {sourceEmptyMessage(source as GovSource, {
        status,
        reason: reason ?? null,
      })}
    </p>
  ) : null;

/** 원티드에서 사라진 회사. 다른 출처도 찾지 않으므로 이유를 하나로 알림 */
const isGone = ({ address, sources }: CurrentCompanyView) =>
  !address &&
  sources.some((s) => s.source === "WANTED" && s.status === "NO_MATCH") &&
  !sources.some((s) => s.status === "FETCHED");

export const CurrentCompanyStatus = ({
  company,
  disabled,
  onClear,
}: {
  company: CurrentCompanyView;
  disabled: boolean;
  onClear: () => void;
}) => (
  <div className="space-y-3 text-sm">
    <div className="flex items-center gap-3">
      <span className="font-semibold text-gray-900">
        {company.name ?? `원티드 회사 ${company.externalId}`}
      </span>
      {company.formerName && (
        <span className="text-xs text-gray-500">옛 {company.formerName}</span>
      )}
      <button
        type="button"
        disabled={disabled}
        onClick={onClear}
        className="min-h-8 text-xs text-gray-500 underline"
      >
        지우기
      </button>
    </div>
    {company.address && (
      <p className="max-w-sm text-xs text-gray-500">
        {company.address}
        <br />
        원티드는 이름으로 찾을 수 없어요. 원티드에 회사 페이지가 있으면 지우고
        주소로 등록해 주세요.
      </p>
    )}
    {isGone(company) && (
      <p className="max-w-sm text-xs text-gray-500">
        원티드에서 이 회사를 찾지 못했어요. 지우고 주소를 다시 확인해 주세요.
      </p>
    )}
    <ul className="max-w-sm divide-y divide-gray-100">
      {company.sources.map((item) => (
        <li key={item.source} className="py-1.5">
          <div className="flex justify-between">
            <span className="text-gray-700">{SOURCE_NAMES[item.source]}</span>
            <span
              className={
                item.status === "FETCHED"
                  ? "font-semibold text-[#1f7f7b]"
                  : "text-gray-500"
              }
            >
              {STATUS_NAMES[item.status]}
            </span>
          </div>
          {!isGone(company) && <Reason item={item} />}
        </li>
      ))}
    </ul>
    {company.sources.some(({ status }) => status === "PENDING") && (
      <p className="text-xs text-gray-500">
        매시 정각에 모아요. 보통 한 시간 안에 채워지고, 원티드가 막히면 더
        걸려요.
      </p>
    )}
  </div>
);
