package com.hirelog.api.relation.domain.type

/** 공고를 저장할 때 고르는 단계. 회사에 붙어 같은 회사의 공고가 모두 같은 값. 앞이 더 높음 */
enum class CompanyInterestLevel {
    TOP,
    INTERESTED,
    WATCHING,

    /** 목록에서 숨김. 관리자가 고르면 수집기도 그 회사를 건너뜀 */
    EXCLUDED,
}
