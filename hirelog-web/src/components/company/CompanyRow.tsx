import { Link } from "react-router-dom";
import type { CompanyProfileListView } from "../../types/company";
import {
  metricLabelWithYear,
  metricOrigin,
  metricValue,
} from "../../utils/companyInfo";

/** 회사 목록의 한 줄 */
export function CompanyRow({ company }: { company: CompanyProfileListView }) {
  return (
    <li>
      <Link
        to={`/companies/${company.id}`}
        className="grid gap-4 px-6 py-5 transition-colors hover:bg-gray-50 md:grid-cols-[1.2fr_2fr] md:items-center"
      >
        <div className="min-w-0">
          <p className="break-words font-bold text-gray-900">{company.name}</p>
          {company.industry && (
            <p className="mt-0.5 text-sm text-gray-500">{company.industry}</p>
          )}
        </div>
        {company.summary.length > 0 ? (
          <dl className="grid grid-cols-2 gap-4 sm:grid-cols-3">
            {company.summary.map((metric) => (
              <div key={metric.type} title={metricOrigin(metric)}>
                <dt className="text-xs text-gray-500">
                  {metricLabelWithYear(metric)}
                </dt>
                <dd className="mt-0.5 text-sm font-bold text-gray-900">
                  {metricValue(metric)}
                </dd>
              </div>
            ))}
          </dl>
        ) : (
          <p className="text-sm text-gray-500">모은 수치가 없어요.</p>
        )}
      </Link>
    </li>
  );
}
