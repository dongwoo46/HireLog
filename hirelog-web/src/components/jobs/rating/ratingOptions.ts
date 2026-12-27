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
        aspect: "CULTURE",
        label: "개발 문화·근무 환경",
        reasons: [
          ["FLEXIBLE_WORK", "유연한 근무"],
          ["GOOD_ENGINEERING", "개발 문화가 좋음"],
          ["LONG_HOURS", "일이 많아 보임"],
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
  {
    title: "붙을 수 있나",
    aspects: [
      {
        aspect: "DOCUMENT",
        label: "서류",
        reasons: [
          ["MEETS_REQUIREMENTS", "요건을 충족함"],
          ["LACKS_YEARS", "연차가 부족함"],
          ["LACKS_SKILLS", "기술이 부족함"],
        ],
      },
      {
        aspect: "ASSIGNMENT",
        label: "과제·코딩 테스트",
        reasons: [
          ["STRONG_AT_ASSIGNMENT", "과제에 자신 있음"],
          ["WEAK_AT_CODING_TEST", "코딩 테스트가 부담됨"],
        ],
      },
      {
        aspect: "INTERVIEW",
        label: "면접",
        reasons: [
          ["HAS_STORY", "보여 줄 경험이 있음"],
          ["LACKS_STORY", "보여 줄 경험이 부족함"],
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
