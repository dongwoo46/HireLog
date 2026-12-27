import type { JobGroup } from "../../types/jobSummary";
import { DOMAIN_LABELS } from "./domainLabels.ts";

// 서버 JobGroup 의 categoryNames 와 같음
const GROUP_OF_CATEGORY: Record<string, JobGroup> = {
  "IT / Software": "DEVELOPMENT",
  "Data / AI": "DEVELOPMENT",
  "Infrastructure / Platform": "DEVELOPMENT",
  "Security / Quality": "DEVELOPMENT",
  "IT Planning / Support": "DEVELOPMENT",
  "Product / Planning": "PLANNING",
};

/** 모으지 않는 직군(인사, 영업 등)의 직무는 고르는 값에서 뺌 */
export const inJobGroup = (
  position: { category?: { name: string } },
  group?: JobGroup,
): boolean => {
  const found = GROUP_OF_CATEGORY[position.category?.name ?? ""];
  return group ? found === group : found !== undefined;
};

/** «기타» 는 분류하지 못했다는 뜻이라 고르는 값에서 뺌 */
export const COMPANY_DOMAIN_OPTIONS = Object.entries(DOMAIN_LABELS)
  .filter(([value]) => value !== "OTHER")
  .map(([value, label]) => ({ value, label }));
