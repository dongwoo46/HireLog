import { useState } from "react";
import { useAddCompany } from "../../hooks/useAddCompany";
import { PensionWorkplaces } from "./PensionWorkplaces";

const INPUT =
  "h-10 w-full max-w-sm rounded-lg border border-gray-200 px-3 text-sm outline-none focus:border-[#3FB6B2]";

/** 국민연금에서 사업장을 고르고 원티드 주소를 더해 회사를 추가 */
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
        원티드에서 회사 페이지를 열어 주소를 붙이고, 국민연금에서 같은 회사를
        골라 주세요. 회사 정보는 매시 정각에 모아 채워요.
      </p>
      <input
        aria-label="원티드 회사 주소"
        placeholder="wanted.co.kr/company/번호"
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
      {!hasAddress && (
        <p className="text-xs text-gray-500">
          원티드 주소를 먼저 넣어야 사업장을 고를 수 있어요.
        </p>
      )}
      <PensionWorkplaces
        name={name.trim()}
        disabled={isAdding || !hasAddress}
        onChoose={(workplace) => add({ wantedAddress, workplace })}
      />
    </section>
  );
}
