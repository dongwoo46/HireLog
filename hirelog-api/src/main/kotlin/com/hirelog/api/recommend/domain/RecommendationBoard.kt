package com.hirelog.api.recommend.domain

import com.hirelog.api.job.domain.type.JobGroup
import java.time.LocalDateTime
import kotlin.math.ceil

/** 공고 하나에 매긴 점수. 모르는 카테고리는 scores 에 없음 */
data class PostingScore(
    val jobSummaryId: Long,
    /** 개발도 기획도 아니면 null */
    val jobGroup: JobGroup?,
    val isOpen: Boolean,
    val scores: Map<RecommendCategory, Double>,
    /** 요구 연차가 «준비가 필요함» 으로 알릴 만큼 많은지 */
    val isShortOfYears: Boolean = false,
)

/** 화면에 보일 점수의 근거. 줄 세우는 데는 쓰지 않아 보이는 공고만 읽음 */
data class PostingReason(
    val evidence: Map<RecommendCategory, Map<String, Any?>>,
    val readiness: Map<String, Any?>,
)

/** 추천 안 함은 null 로 둠 */
enum class RecommendLevel { STRONG, RECOMMENDED }

/** 줄 세우는 자리. 앞의 값부터 견주고 클수록 앞 */
data class RankKey(
    /** 견줄 점수가 있으면 3, 그 카테고리만 모르면 2, 연차가 많이 모자라면 1, 아직 계산 전이면 0 */
    val tier: Int,
    val score: Double,
    val total: Double,
    val jobSummaryId: Long,
) : Comparable<RankKey> {
    override fun compareTo(other: RankKey): Int = ORDER.compare(this, other)

    companion object {
        const val SCORED = 3
        const val UNKNOWN = 2
        const val SHORT_OF_YEARS = 1
        const val NOT_COMPUTED = 0
        private val ORDER = compareBy(RankKey::tier, RankKey::score, RankKey::total, RankKey::jobSummaryId)
    }
}

/**
 * 한 시각의 점수에 비중을 곱해 만든 순위표
 *
 * 종합은 가운데(0.5)에서 카테고리마다 벗어난 만큼을 비중대로 더한 값. 모르는 카테고리는 올리지도 내리지도 않음
 * 연차가 많이 모자란 공고는 종합을 크게 낮추고 맨 뒤에 둠
 */
class RecommendationBoard(
    /** 이 시각까지의 점수로 만듦. 계산한 적이 없으면 null */
    val asOf: LocalDateTime?,
    /** 배운 비중까지 더한 값 */
    val weights: RecommendWeights,
    scored: List<PostingScore>,
    /** 배운 적이 없으면 null */
    val taste: LearnedTaste? = null,
) {
    companion object {
        const val MIDDLE = 0.5
        private const val STRONG_SHARE = 0.05
        private const val RECOMMENDED_SHARE = 0.2
        private const val STRONG_STARS = 4.0

        // 연봉과 성장 점수는 요구 연차가 높을수록 올라, 지원하기 어려운 공고가 앞서는 것을 누름
        private const val SHORT_YEARS_FACTOR = 0.2

        // 비중과 상관없이 낮으면 강추하지 않는 카테고리
        private val REQUIRED = listOf(RecommendCategory.GROWTH, RecommendCategory.DIRECTION)
    }

    private val postings = scored.associateBy { it.jobSummaryId }
    private val totals =
        postings.mapValues { (_, posting) ->
            val total = MIDDLE + effectsOf(posting).values.sum()
            if (posting.isShortOfYears) total * SHORT_YEARS_FACTOR else total
        }
    private val levels =
        scored
            // 아는 것이 하나도 없으면 종합이 가운데일 뿐 추천할 근거가 없음
            .filter { it.isOpen && it.scores.isNotEmpty() && !it.isShortOfYears }
            .groupBy { it.jobGroup }
            .values
            .flatMap(::levelsIn)
            .toMap()

    fun find(jobSummaryId: Long): PostingScore? = postings[jobSummaryId]

    fun totalOf(jobSummaryId: Long): Double = totals.getValue(jobSummaryId)

    fun levelOf(jobSummaryId: Long): RecommendLevel? = levels[jobSummaryId]

    fun idsAt(chosen: Set<RecommendLevel>): Set<Long> = levels.filterValues { it in chosen }.keys

    /** 카테고리마다 종합을 올리거나 내린 만큼. 모르는 카테고리는 없음 */
    fun effectsOf(posting: PostingScore): Map<RecommendCategory, Double> =
        posting.scores.mapValues { (category, score) -> weights.shareOf(category) * (score - MIDDLE) }

    /** @param category 비우면 종합 */
    fun keyOf(
        jobSummaryId: Long,
        category: RecommendCategory?,
    ): RankKey {
        val posting = find(jobSummaryId) ?: return RankKey(RankKey.NOT_COMPUTED, 0.0, 0.0, jobSummaryId)
        val total = totalOf(jobSummaryId)
        val score = if (category == null) total else posting.scores[category]
        val tier =
            when {
                posting.isShortOfYears -> RankKey.SHORT_OF_YEARS
                score == null -> RankKey.UNKNOWN
                else -> RankKey.SCORED
            }
        return RankKey(tier, score ?: 0.0, total, jobSummaryId)
    }

    private fun levelsIn(group: List<PostingScore>): List<Pair<Long, RecommendLevel>> {
        val best = group.sortedByDescending { keyOf(it.jobSummaryId, null) }
        val strongCount = countOf(group.size, STRONG_SHARE)
        return best.take(countOf(group.size, RECOMMENDED_SHARE)).mapIndexed { index, posting ->
            val isStrong = index < strongCount && isFitting(posting) && isLiked(posting)
            posting.jobSummaryId to if (isStrong) RecommendLevel.STRONG else RecommendLevel.RECOMMENDED
        }
    }

    private fun isFitting(posting: PostingScore): Boolean {
        val known = REQUIRED.mapNotNull { posting.scores[it] }
        return known.isNotEmpty() && known.none { it < MIDDLE }
    }

    private fun isLiked(posting: PostingScore): Boolean {
        val expected = taste?.expectStars(totalOf(posting.jobSummaryId)) ?: return true
        return expected >= STRONG_STARS
    }

    private fun countOf(
        size: Int,
        share: Double,
    ): Int = ceil(size * share).toInt()
}
