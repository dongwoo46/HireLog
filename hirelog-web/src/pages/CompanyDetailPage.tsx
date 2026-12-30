import { Link, useParams } from "react-router-dom";
import { CompanyCorporationSection } from "../components/company/CompanyCorporationSection";
import { CompanyDisclosureSection } from "../components/company/CompanyDisclosureSection";
import { CompanyPensionSection } from "../components/company/CompanyPensionSection";
import { CompanySection } from "../components/company/CompanySection";
import { CompanyVentureSection } from "../components/company/CompanyVentureSection";
import { SalaryEstimateSection } from "../components/company/SalaryEstimateSection";
import { WantedCompanySection } from "../components/company/WantedCompanySection";
import { useCompany } from "../hooks/useCompanies";
import type { CompanyProfileDetailView } from "../types/company";
import { wantedWaitingMessage } from "../utils/companyInfo";

function CompanyDetail({ company }: { company: CompanyProfileDetailView }) {
  const wantedWaiting = wantedWaitingMessage(company.wantedStatus);
  return (
    <>
      <h1 className="break-words text-2xl font-bold text-gray-900">
        {company.name}
      </h1>
      {company.wanted && <WantedCompanySection company={company.wanted} />}
      {wantedWaiting && (
        <CompanySection title="원티드">
          <p className="text-[15px] text-gray-600">{wantedWaiting}</p>
        </CompanySection>
      )}
      <CompanyPensionSection source={company.pension} />
      <CompanyCorporationSection source={company.corporation} />
      {company.disclosure && (
        <CompanyDisclosureSection source={company.disclosure} />
      )}
      {company.venture && <CompanyVentureSection source={company.venture} />}
      {company.estimate ? (
        <SalaryEstimateSection estimate={company.estimate} />
      ) : (
        <CompanySection title="계산한 추정값">
          <p className="text-[15px] text-gray-600">
            국민연금 값이 없거나 부족해 추정 연봉을 계산하지 못했어요.
          </p>
        </CompanySection>
      )}
    </>
  );
}

export default function CompanyDetailPage() {
  const { id } = useParams();
  const { company, isMissing, hasFailed, refetch } = useCompany(Number(id));

  return (
    <div className="min-h-screen bg-[#F8F9FA] px-4 pb-20 pt-24 sm:px-6">
      <div className="mx-auto max-w-5xl space-y-6">
        <Link
          to="/companies"
          className="inline-block text-sm font-bold text-gray-600 hover:text-gray-900"
        >
          회사 목록
        </Link>
        {company ? (
          <CompanyDetail company={company} />
        ) : isMissing ? (
          <p className="text-gray-600">없는 회사예요.</p>
        ) : hasFailed ? (
          <div role="alert" className="text-gray-600">
            <p>회사 정보를 불러오지 못했어요.</p>
            <button
              onClick={() => refetch()}
              className="mt-3 text-sm font-bold text-[#1f8a83] underline"
            >
              다시 시도
            </button>
          </div>
        ) : (
          <p role="status" className="text-gray-600">
            회사 정보를 불러오고 있어요.
          </p>
        )}
      </div>
    </div>
  );
}
