import type { CompanyMetricView } from "../../types/jobSummary";
import {
  METRIC_LABELS,
  metricOrigin,
  metricValue,
} from "../../utils/companyInfo";

export function CompanyMetricList({
  metrics,
}: {
  metrics: CompanyMetricView[];
}) {
  if (!metrics.length) return null;
  return (
    <dl className="grid gap-6 sm:grid-cols-3">
      {metrics.map((metric) => (
        <div key={metric.type}>
          <dt className="text-sm text-gray-500">
            {METRIC_LABELS[metric.type]}
          </dt>
          <dd className="mt-1 text-lg font-bold text-gray-900">
            {metricValue(metric)}
          </dd>
          <dd className="mt-0.5 text-xs text-gray-500">
            {metricOrigin(metric)}
          </dd>
        </div>
      ))}
    </dl>
  );
}
