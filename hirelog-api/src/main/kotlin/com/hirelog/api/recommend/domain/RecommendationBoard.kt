package com.hirelog.api.recommend.domain

import com.hirelog.api.job.domain.type.JobGroup
import java.time.LocalDateTime
import kotlin.math.ceil

/** 공고 하나에 매긴 점수. 모르는 카테고리는 scores 에 없음 */
data class PostingPrediction(
    val jobSummaryId: Long,
    /** 개발도 기획도 아니면 null */
    val jobGroup: JobGroup?,
    val isOpen: Boolean,
    val scores: Map<RecommendCategory, Double>,
    val evidence: Map<RecommendCategory, Map<String, Any?>>,
    val readiness: Map<String, Any?>,
)

/** 추천 안 함은 null 로 둠 */
enum class RecommendLevel { STRONG, RECOMMENDED }

/** 줄 세우는 자리. 앞의 값부터 견주고 클수록 앞 */
data class RankKey(
    /** 견줄 점수가 있으면 2, 그 카테고리만 모르면 1, 아직 계산 전이면 0 */
    val tier: Int,
    val score: Double,
    val total: Double,
    val jobSummaryId: Long,
) : Comparable<RankKey> {
    override fun compareTo(other: RankKey): Int = ORDER.compare(this, other)

    companion object {
        const val SCORED = 2
        const val UNKNOWN = 1
        const val NOT_COMPUTED = 0
        private val ORDER = compareBy(RankKey::tier, RankKey::score, RankKey::total, RankKey::jobSummaryId)
    }
}

/**
 * 한 시각의 점수에 비중을 곱해 만든 순위표
 *
 * 종합은 가운데(0.5)에서 카테고리마다 벗어난 만큼을 비중대로 더한 값. 모르는 카테고리는 올리지도 내리지도 않음
 */
class RecommendationBoard(
    /** 이 시각까지의 점수로 만듦. 계산한 적이 없으면 null */
    val asOf: LocalDateTime?,
    val weights: RecommendWeights,
    predictions: List<PostingPrediction>,
) {
    companion object {
        private const val MIDDLE = 0.5
        private const val STRONG_SHARE = 0.05
        private const val RECOMMENDED_SHARE = 0.2

        // 비중과 상관없이 낮으면 강추하지 않는 카테고리
        private val REQUIRED = listOf(RecommendCategory.GROWTH, RecommendCategory.DIRECTION)
    }

    private val predictions = predictions.associateBy { it.jobSummaryId }
    private val totals = this.predictions.mapValues { (_, prediction) -> MIDDLE + effectsOf(prediction).values.sum() }
    private val levels =
        predictions
            .filter { it.isOpen }
            .groupBy { it.jobGroup }
            .values
            .flatMap(::levelsIn)
            .toMap()

    fun find(jobSummaryId: Long): PostingPrediction? = predictions[jobSummaryId]

    fun totalOf(jobSummaryId: Long): Double = totals.getValue(jobSummaryId)

    fun levelOf(jobSummaryId: Long): RecommendLevel? = levels[jobSummaryId]

    /** 카테고리마다 종합을 올리거나 내린 만큼. 모르는 카테고리는 없음 */
    fun effectsOf(prediction: PostingPrediction): Map<RecommendCategory, Double> =
        prediction.scores.mapValues { (category, score) -> weights.shareOf(category) * (score - MIDDLE) }

    /** @param category 비우면 종합 */
    fun keyOf(
        jobSummaryId: Long,
        category: RecommendCategory?,
    ): RankKey {
        val prediction = find(jobSummaryId) ?: return RankKey(RankKey.NOT_COMPUTED, 0.0, 0.0, jobSummaryId)
        val total = totalOf(jobSummaryId)
        val score = if (category == null) total else prediction.scores[category]
        return if (score == null) {
            RankKey(RankKey.UNKNOWN, 0.0, total, jobSummaryId)
        } else {
            RankKey(RankKey.SCORED, score, total, jobSummaryId)
        }
    }

    private fun levelsIn(group: List<PostingPrediction>): List<Pair<Long, RecommendLevel>> {
        val best = group.sortedByDescending { keyOf(it.jobSummaryId, null) }
        val strongCount = countOf(group.size, STRONG_SHARE)
        return best.take(countOf(group.size, RECOMMENDED_SHARE)).mapIndexed { index, prediction ->
            val isStrong = index < strongCount && REQUIRED.none { (prediction.scores[it] ?: MIDDLE) < MIDDLE }
            prediction.jobSummaryId to if (isStrong) RecommendLevel.STRONG else RecommendLevel.RECOMMENDED
        }
    }

    private fun countOf(
        size: Int,
        share: Double,
    ): Int = ceil(size * share).toInt()
}
