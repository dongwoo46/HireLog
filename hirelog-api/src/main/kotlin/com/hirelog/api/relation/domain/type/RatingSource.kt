package com.hirelog.api.relation.domain.type

/** 평가할 공고를 고른 방식. 검증할 때 치우친 평점을 가려내는 데 씀 */
enum class RatingSource {
    /** 목록이나 상세에서 직접 고름 */
    DIRECT,

    /** 처음에 고르게 뽑아 준 공고 */
    FIRST_ROUND,
}
