package com.hirelog.api.recommend.domain

// 중요도의 순서는 사용자가 정했고 숫자는 시작값(ml-recommendation.md 1절)
private const val MOST_IMPORTANT = 18
private const val IMPORTANT = 12
private const val CONSIDERED = 4

/** 추천 점수를 나눠 매기는 기준. 이름은 수집기 start_score.py 와 같음 */
enum class RecommendCategory(
    /** 회원이 바꾸기 전의 비중. 합은 100 */
    val defaultWeight: Int,
) {
    GROWTH(MOST_IMPORTANT),
    DIRECTION(MOST_IMPORTANT),
    SCALE(IMPORTANT),
    DOMAIN(IMPORTANT),
    PAY(IMPORTANT),
    FAME(CONSIDERED),
    ROLE(CONSIDERED),
    TECH(CONSIDERED),
    STABILITY(CONSIDERED),
    COMPANY_GROWTH(CONSIDERED),
    CULTURE(CONSIDERED),
    WORK_STYLE(CONSIDERED),
}
