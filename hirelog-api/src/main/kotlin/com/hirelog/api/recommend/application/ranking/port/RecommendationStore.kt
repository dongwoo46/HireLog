package com.hirelog.api.recommend.application.ranking.port

import com.hirelog.api.recommend.domain.LearnedTaste
import com.hirelog.api.recommend.domain.PostingReason
import com.hirelog.api.recommend.domain.PostingScore
import com.hirelog.api.recommend.domain.RecommendWeights
import java.time.LocalDateTime

interface RecommendationStore {
    /** 마지막으로 새 점수나 배운 취향을 남긴 시각. 계산한 적이 없으면 null */
    fun findLatestTime(memberId: Long): LocalDateTime?

    /** 활성 공고마다 그 시각까지의 마지막 점수 */
    fun findScores(
        memberId: Long,
        asOf: LocalDateTime,
    ): List<PostingScore>

    /** 그 시각까지의 마지막 점수에 붙은 근거. 공고 번호 → 근거 */
    fun findReasons(
        memberId: Long,
        asOf: LocalDateTime,
        jobSummaryIds: Collection<Long>,
    ): Map<Long, PostingReason>

    /** 그 시각까지의 마지막 것. 배운 적이 없으면 null */
    fun findTaste(
        memberId: Long,
        asOf: LocalDateTime,
    ): LearnedTaste?

    /** 회원이 정한 비중. 정한 적이 없으면 null */
    fun findWeights(memberId: Long): RecommendWeights?

    fun saveWeights(
        memberId: Long,
        weights: RecommendWeights,
    )
}
