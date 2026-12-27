package com.hirelog.api.recommend.domain

/** 카테고리마다 얼마나 중요한지. 합이 100 이 아니어도 합에서 차지하는 몫으로 씀 */
data class RecommendWeights(
    val values: Map<RecommendCategory, Int>,
) {
    init {
        require(values.keys == RecommendCategory.entries.toSet()) { "카테고리 12개의 비중을 모두 보내 주세요." }
        require(values.values.all { it in 0..MAX_WEIGHT }) { "비중은 0에서 $MAX_WEIGHT 사이로 적어 주세요." }
        require(values.values.any { it > 0 }) { "비중을 하나는 0보다 크게 적어 주세요." }
    }

    private val total = values.values.sum().toDouble()

    fun shareOf(category: RecommendCategory): Double = values.getValue(category) / total

    companion object {
        const val MAX_WEIGHT = 100
        val DEFAULT = RecommendWeights(RecommendCategory.entries.associateWith { it.defaultWeight })
    }
}
