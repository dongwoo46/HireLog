package com.hirelog.api.recommend.domain

import kotlin.math.roundToInt

/** 수집기가 별점에서 배운 취향. 카테고리 점수에는 이미 더해져 있고 비중은 여기서 더함 */
data class LearnedTaste(
    val ratingCount: Int,
    /** 다음 별점을 배우기 전보다 못 맞히면 false. 점수도 배우기 전의 것 */
    val isUsed: Boolean,
    /** 정한 비중의 몫(합이 1)에 더할 값 */
    val weightShifts: Map<RecommendCategory, Double>,
    /** 예상 별점 = intercept + slope × (종합 - 0.5) */
    val intercept: Double,
    val slope: Double,
    /** 평점이 모자라 비교하지 않았으면 null */
    val check: TasteCheck?,
) {
    private val isWeightLearned = isUsed && weightShifts.values.any { it != 0.0 }

    /** 정한 비중에 배운 비중을 더해 백분율로 맞춤. 배운 것이 없으면 그대로 */
    fun adjust(weights: RecommendWeights): RecommendWeights {
        if (!isWeightLearned) return weights
        val shares =
            RecommendCategory.entries.associateWith { (weights.shareOf(it) + (weightShifts[it] ?: 0.0)).coerceAtLeast(0.0) }
        val whole = shares.values.sum()
        return RecommendWeights(shares.mapValues { (_, share) -> (share / whole * PERCENT).roundToInt() })
    }

    /** 평점이 적으면 예상이 평균 쪽으로 모여 믿을 수 없으므로 null */
    fun expectStars(total: Double): Double? =
        if (isUsed && ratingCount >= MIN_RATINGS) intercept + slope * (total - RecommendationBoard.MIDDLE) else null

    companion object {
        const val MIN_RATINGS = 30
        private const val PERCENT = 100
    }
}

/** 앞의 별점으로 배워 뒤의 별점을 맞혀 본 결과 */
data class TasteCheck(
    val learned: TasteAccuracy,
    val start: TasteAccuracy,
    /** 고르게 뽑은 공고의 평점만 잰 값. 그런 평점이 없으면 null */
    val even: EvenCheck?,
)

data class EvenCheck(
    val learned: TasteAccuracy,
    val start: TasteAccuracy,
)

data class TasteAccuracy(
    /** 예상 별점과 매긴 별점의 차이(별 개수) */
    val error: Double,
)
