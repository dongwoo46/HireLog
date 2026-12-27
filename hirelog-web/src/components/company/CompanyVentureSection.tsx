import type {
  CompanySourceView,
  CompanyVentureView,
} from "../../types/company";
import { sourceEmptyMessage, venturePeriod } from "../../utils/companyInfo";
import { CompanyFactList } from "./CompanyFactList";
import { CompanySection } from "./CompanySection";

const TITLE = "벤처기업명단";

function VentureContent({ venture }: { venture: CompanyVentureView }) {
  const listedOn = venture.listedOn ? `${venture.listedOn} 기준 ` : "";
  return (
    <CompanySection
      title={TITLE}
      footnote={`중소벤처기업부의 ${listedOn}명단에서 이름과 지역으로 찾았고 ${venture.collectedAt}에 마지막으로 확인했어요. 명단은 1년에 한 번 갱신돼 그 뒤에 다시 받은 벤처 확인은 나오지 않아요.`}
    >
      <CompanyFactList
        facts={[
          { label: "회사", value: venture.companyName },
          { label: "지역", value: venture.address },
        ]}
      />
      {venture.certificates.map((certificate) => (
        <CompanyFactList
          key={`${certificate.type}-${certificate.startsOn}`}
          facts={[
            { label: "확인 유형", value: certificate.type },
            {
              label: "유효 기간",
              value: venturePeriod(certificate, new Date()),
            },
            { label: "업종", value: certificate.industry },
            { label: "주생산품", value: certificate.product },
          ]}
        />
      ))}
    </CompanySection>
  );
}

export function CompanyVentureSection({
  source,
}: {
  source: CompanySourceView<CompanyVentureView>;
}) {
  if (source.data) return <VentureContent venture={source.data} />;
  return (
    <CompanySection title={TITLE}>
      <p className="text-[15px] text-gray-600">
        {sourceEmptyMessage("VENTURE", source)}
      </p>
    </CompanySection>
  );
}
