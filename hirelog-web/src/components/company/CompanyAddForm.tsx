import { useState } from "react";
import { useAddCompany } from "../../hooks/useAddCompany";
import { PensionWorkplaces } from "./PensionWorkplaces";

const INPUT =
  "h-10 w-full max-w-sm rounded-lg border border-gray-200 px-3 text-sm outline-none focus:border-[#3FB6B2]";

/** 국민연금 사업장이나 원티드 주소로 회사를 추가. 둘 다 넣으면 함께 저장 */
export function CompanyAddForm() {
  const [wantedAddress, setWantedAddress] = useState("");
  const [name, setName] = useState("");
  const { add, isAdding } = useAddCompany();
  const hasAddress = Boolean(wantedAddress.trim());
  return (
    <section
      aria-label="회사 추가"
      className="mb-4 space-y-2.5 rounded-3xl border border-gray-100 bg-white p-6"
    >
      <p className="text-xs text-gray-500">
        국민연금에서 회사를 고르면 등록돼요. 원티드 주소는 있으면 함께 넣어
        주세요. 나머지 정보는 매시 정각에 모아 채워요.
      </p>
      <input
        aria-label="원티드 회사 주소(선택)"
        placeholder="원티드 회사 주소 (선택)"
        value={wantedAddress}
        onChange={(e) => setWantedAddress(e.target.value)}
        className={INPUT}
      />
      <input
        type="search"
        aria-label="국민연금에서 찾을 회사 이름"
        placeholder="회사 이름"
        value={name}
        onChange={(e) => setName(e.target.value)}
        className={INPUT}
      />
      <PensionWorkplaces
        name={name.trim()}
        disabled={isAdding}
        onChoose={(workplace) =>
          add({ wantedAddress: wantedAddress.trim() || undefined, workplace })
        }
      />
      {hasAddress && (
        <button
          type="button"
          disabled={isAdding}
          onClick={() => add({ wantedAddress })}
          className="block min-h-11 rounded-xl border border-gray-200 px-4 text-sm font-semibold text-gray-700 disabled:opacity-50"
        >
          원티드 주소만으로 추가
        </button>
      )}
    </section>
  );
}
