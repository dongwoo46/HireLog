import type {
  ApplyIntent,
  CompanyInterestLevel,
  RatingAspect,
} from "../../../types/jobCard";

export interface AspectOption {
  aspect: RatingAspect;
  label: string;
  /** API 의 RatingReason 과 같은 코드 */
  reasons: [code: string, label: string][];
}

export const ASPECT_GROUPS: { title: string; aspects: AspectOption[] }[] = [
  {
    title: "나와 맞나",
    aspects: [
      {
        aspect: "WORK",
        label: "업무",
        reasons: [
          ["BUILD_NEW", "새로 만드는 일"],
          ["MOSTLY_OPERATION", "운영 업무 위주"],
          ["SIMILAR_TO_MINE", "해 본 일과 비슷함"],
          ["VAGUE_WORK", "업무가 모호함"],
        ],
      },
      {
        aspect: "TECH",
        label: "기술",
        reasons: [
          ["KNOWN_TECH", "쓰던 기술"],
          ["WANT_TO_LEARN", "배우고 싶은 기술"],
          ["DISLIKED_TECH", "쓰기 싫은 기술"],
        ],
      },
      {
        aspect: "DIRECTION",
        label: "방향성",
        reasons: [
          ["WANTED_ROLE", "하고 싶은 직무"],
          ["DIFFERENT_ROLE", "원하는 직무와 다름"],
        ],
      },
      {
        aspect: "DOMAIN",
        label: "서비스·도메인",
        reasons: [
          ["LIKED_DOMAIN", "관심 있는 분야"],
          ["DISLIKED_DOMAIN", "관심 없는 분야"],
        ],
      },
    ],
  },
  {
    title: "원하는 회사인가",
    aspects: [
      {
        aspect: "COMPANY",
        label: "회사",
        reasons: [
          ["WELL_KNOWN", "잘 알려진 회사"],
          ["STABLE", "안정적임"],
          ["TOO_SMALL", "규모가 작음"],
          ["UNSTABLE", "재무가 불안함"],
        ],
      },
      {
        aspect: "FAME",
        label: "이름값",
        reasons: [
          ["PROUD_NAME", "이름이 알려짐"],
          ["UNKNOWN_NAME", "처음 듣는 회사"],
        ],
      },
      {
        aspect: "CULTURE",
        label: "개발 문화·근무 환경",
        reasons: [
          ["FLEXIBLE_WORK", "유연한 근무"],
          ["GOOD_ENGINEERING", "개발 문화가 좋음"],
          ["LONG_HOURS", "일이 많아 보임"],
        ],
      },
      {
        aspect: "WORK_STYLE",
        label: "재택·근무 시간",
        reasons: [
          ["REMOTE_OK", "재택 가능"],
          ["FLEXIBLE_HOURS", "근무 시간이 자유로움"],
          ["OFFICE_ONLY", "출근해야 함"],
        ],
      },
    ],
  },
  {
    title: "지금보다 나은가",
    aspects: [
      {
        aspect: "CAREER_VALUE",
        label: "이직 가치",
        reasons: [
          ["BIGGER_SERVICE", "더 큰 서비스"],
          ["STRONGER_RESUME", "경력에 도움이 됨"],
          ["NO_BETTER_THAN_NOW", "지금과 비슷함"],
        ],
      },
      {
        aspect: "SCALE",
        label: "다루는 규모",
        reasons: [
          ["BIG_TRAFFIC", "큰 트래픽을 다룸"],
          ["SMALL_SCALE", "다루는 규모가 작음"],
        ],
      },
      {
        aspect: "ROLE",
        label: "역할·직급",
        reasons: [
          ["LEADS_WORK", "일을 이끄는 자리"],
          ["HIGHER_POSITION", "직급이 올라감"],
          ["NARROW_ROLE", "맡는 범위가 좁음"],
        ],
      },
      {
        aspect: "PAY",
        label: "연봉·보상",
        reasons: [
          ["HIGHER_PAY", "연봉이 높음"],
          ["GOOD_REWARD", "보상이 좋음"],
          ["LOWER_PAY", "연봉이 낮음"],
        ],
      },
      {
        aspect: "GROWTH",
        label: "성장성",
        reasons: [
          ["FAST_GROWING", "빠르게 크는 회사"],
          ["GOOD_COLLEAGUES", "배울 동료가 있음"],
          ["LITTLE_GROWTH", "성장이 더딤"],
        ],
      },
    ],
  },
];

export const INTENTS: [ApplyIntent, string][] = [
  ["APPLY_NOW", "지금 지원"],
  ["CONSIDER", "고민 중"],
  ["NO", "지원 안 함"],
];

export const INTERESTS: {
  level: CompanyInterestLevel;
  label: string;
  hint: string;
}[] = [
  { level: "TOP", label: "최고 관심", hint: "가장 가고 싶은 회사" },
  { level: "INTERESTED", label: "관심", hint: "공고가 뜨면 볼 회사" },
  { level: "WATCHING", label: "지켜보기", hint: "당장은 아닌 회사" },
  { level: "EXCLUDED", label: "제외", hint: "숨기고 더 모으지 않음" },
];
