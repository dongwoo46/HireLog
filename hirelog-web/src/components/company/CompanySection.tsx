import type { ReactNode } from "react";

interface CompanySectionProps {
  title: string;
  /** 어디서 언제 모은 값인지 */
  footnote?: string;
  children: ReactNode;
}

/** 회사 정보의 출처 하나 */
export function CompanySection({
  title,
  footnote,
  children,
}: CompanySectionProps) {
  return (
    <section className="rounded-3xl border border-gray-100 bg-white px-6 py-8 sm:px-10">
      <div className="mx-auto max-w-3xl space-y-7">
        <h2 className="flex items-center gap-2.5 text-lg font-extrabold text-gray-900">
          <span aria-hidden className="h-5 w-1 rounded-full bg-[#3FB6B2]" />
          {title}
        </h2>
        {children}
        {footnote && <p className="text-xs text-gray-500">{footnote}</p>}
      </div>
    </section>
  );
}
