import { useEffect, useState } from 'react';
import { jdSummaryService } from '../services/jdSummaryService';
import type { CompanyInfoView, CompanyMetricType, CompanyMetricView } from '../types/jobSummary';
import { companyHomepageUrl, formatWon } from '../utils/companyInfo';
import { PostingText } from './PostingText';

const METRIC_LABELS: Record<CompanyMetricType, string> = {
    SALES: '매출액',
    AVERAGE_SALARY: '평균 연봉',
    EMPLOYEES: '사원 수',
    HIRED: '최근 1년 입사',
    LEFT: '최근 1년 퇴사',
};

const SOURCE_LABELS: Record<string, string> = {
    NPS: '국민연금',
    KODATA: '한국평가데이터',
};

const metricValue = ({ type, value }: CompanyMetricView) =>
    type === 'SALES' || type === 'AVERAGE_SALARY' ? formatWon(value) : `${value.toLocaleString()}명`;

const metricOrigin = ({ source, baseDate }: CompanyMetricView) =>
    [source && (SOURCE_LABELS[source] ?? source), baseDate && `${baseDate} 기준`].filter(Boolean).join(' · ');

function CompanyFacts({ company }: { company: CompanyInfoView }) {
    const homepage = companyHomepageUrl(company.homepage);
    const facts = [
        { label: '업종', value: company.industry },
        { label: '설립', value: company.foundedYear && `${company.foundedYear}년` },
        { label: '기업 형태', value: company.corporationType },
        { label: '대표자', value: company.ownerName },
        { label: '주소', value: company.address },
        {
            label: '홈페이지',
            value: homepage && (
                <a href={homepage} target="_blank" rel="noopener noreferrer" className="text-[#2ca9a1] underline">
                    {company.homepage}
                </a>
            ),
        },
    ].filter((fact) => fact.value);

    return (
        <dl className="grid gap-x-8 gap-y-2.5 text-[15px] sm:grid-cols-2">
            {facts.map((fact) => (
                <div key={fact.label} className="flex gap-3">
                    <dt className="w-20 shrink-0 text-gray-500">{fact.label}</dt>
                    <dd className="min-w-0 break-words text-gray-800">{fact.value}</dd>
                </div>
            ))}
        </dl>
    );
}

function CompanyInfoContent({ company }: { company: CompanyInfoView }) {
    return (
        <section className="rounded-3xl border border-gray-100 bg-white px-6 py-8 sm:px-10">
            <div className="mx-auto max-w-3xl space-y-7">
                <h3 className="flex items-center gap-2.5 text-lg font-extrabold text-gray-900">
                    <span aria-hidden className="h-5 w-1 rounded-full bg-[#3FB6B2]" />
                    회사 정보
                </h3>
                {company.metrics.length > 0 && (
                    <dl className="grid gap-6 sm:grid-cols-3">
                        {company.metrics.map((metric) => (
                            <div key={metric.type}>
                                <dt className="text-sm text-gray-500">{METRIC_LABELS[metric.type]}</dt>
                                <dd className="mt-1 text-lg font-bold text-gray-900">{metricValue(metric)}</dd>
                                <dd className="mt-0.5 text-xs text-gray-500">{metricOrigin(metric)}</dd>
                            </div>
                        ))}
                    </dl>
                )}
                <CompanyFacts company={company} />
                {company.tags.length > 0 && (
                    <ul className="flex flex-wrap gap-2">
                        {company.tags.map((tag) => (
                            <li key={tag} className="rounded-lg bg-gray-100 px-2.5 py-1 text-xs font-semibold text-gray-600">
                                {tag}
                            </li>
                        ))}
                    </ul>
                )}
                {company.description && <PostingText text={company.description} />}
                <p className="text-xs text-gray-500">원티드 회사 페이지에서 {company.collectedAt}에 모은 정보예요.</p>
            </div>
        </section>
    );
}

/** 공고를 낸 회사 정보. 아직 모으지 못한 회사면 아무것도 그리지 않음 */
export function CompanyInfoSection({ jobSummaryId }: { jobSummaryId: number }) {
    const [company, setCompany] = useState<CompanyInfoView | null>(null);
    const [failed, setFailed] = useState(false);

    useEffect(() => {
        let ignore = false;
        setCompany(null);
        setFailed(false);
        jdSummaryService
            .getCompany(jobSummaryId)
            .then((result) => {
                if (!ignore) setCompany(result);
            })
            .catch((error) => {
                console.error(error);
                if (!ignore) setFailed(true);
            });
        return () => {
            ignore = true;
        };
    }, [jobSummaryId]);

    if (failed) return <p className="px-2 text-sm text-gray-500">회사 정보를 불러오지 못했어요.</p>;
    return company && <CompanyInfoContent company={company} />;
}
