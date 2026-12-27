import type { ReactNode } from "react";

interface Props {
  title: string;
  note?: string;
  children: ReactNode;
}

/** 거르는 조건 한 묶음 */
export const FilterGroup = ({ title, note, children }: Props) => (
  <fieldset className="border-b border-gray-100 py-3.5 last:border-0">
    <legend className="float-left mb-2 w-full text-[13px] font-bold text-gray-900">
      {title}
    </legend>
    <div className="clear-both flex flex-wrap gap-1.5">{children}</div>
    {note && <p className="mt-2 text-xs text-gray-500">{note}</p>}
  </fieldset>
);
