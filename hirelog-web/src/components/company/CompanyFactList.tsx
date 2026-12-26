import type { ReactNode } from "react";

export interface CompanyFact {
  label: string;
  value: ReactNode;
}

/** 이름과 값이 한 쌍인 목록. 비어 있는 값은 그리지 않음 */
export function CompanyFactList({ facts }: { facts: CompanyFact[] }) {
  return (
    <dl className="grid gap-x-8 gap-y-2.5 text-[15px] sm:grid-cols-2">
      {facts
        .filter((fact) => fact.value)
        .map((fact) => (
          <div key={fact.label} className="flex gap-3">
            <dt className="w-20 shrink-0 text-gray-500">{fact.label}</dt>
            <dd className="min-w-0 break-words text-gray-800">{fact.value}</dd>
          </div>
        ))}
    </dl>
  );
}
