package com.hirelog.api.relation.domain.type

/** 공고를 나눠 평가하는 항목. 이름이 DB 와 학습 자료에 저장되므로 바꾸지 않음 */
enum class RatingAspect {
    // 나와 맞나
    WORK,
    TECH,
    DIRECTION,
    DOMAIN,

    // 원하는 회사인가
    COMPANY,
    CULTURE,

    // 지금보다 나은가
    CAREER_VALUE,
    PAY,
    GROWTH,

    // 붙을 수 있나
    DOCUMENT,
    ASSIGNMENT,
    INTERVIEW,
}
