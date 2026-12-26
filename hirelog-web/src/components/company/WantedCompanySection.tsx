import type { CompanyInfoView } from "../../types/jobSummary";
import { companyHomepageUrl } from "../../utils/companyInfo";
import { PostingText } from "../PostingText";
import { CompanyFactList } from "./CompanyFactList";
import { CompanyMetricList } from "./CompanyMetricList";
import { CompanySection } from "./CompanySection";

function HomepageLink({ homepage }: { homepage?: string | null }) {
  const url = companyHomepageUrl(homepage);
  if (!url) return null;
  return (
    <a
      href={url}
      target="_blank"
      rel="noopener noreferrer"
      className="text-[#1f8a83] underline"
    >
      {homepage}
    </a>
  );
}

export function WantedCompanySection({
  company,
}: {
  company: CompanyInfoView;
}) {
  const facts = [
    { label: "업종", value: company.industry },
    {
      label: "설립",
      value: company.foundedYear && `${company.foundedYear}년`,
    },
    { label: "기업 형태", value: company.corporationType },
    { label: "대표자", value: company.ownerName },
    { label: "주소", value: company.address },
    {
      label: "홈페이지",
      value: companyHomepageUrl(company.homepage) && (
        <HomepageLink homepage={company.homepage} />
      ),
    },
  ];
  return (
    <CompanySection
      title="원티드"
      footnote={`원티드 회사 페이지에서 ${company.collectedAt}에 모은 정보예요.`}
    >
      <CompanyMetricList metrics={company.metrics} />
      <CompanyFactList facts={facts} />
      {company.tags.length > 0 && (
        <ul className="flex flex-wrap gap-2">
          {company.tags.map((tag) => (
            <li
              key={tag}
              className="rounded-lg bg-gray-100 px-2.5 py-1 text-xs font-semibold text-gray-600"
            >
              {tag}
            </li>
          ))}
        </ul>
      )}
      {company.description && <PostingText text={company.description} />}
    </CompanySection>
  );
}
