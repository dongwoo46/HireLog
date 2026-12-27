package com.hirelog.api.recommend.application.ranking

import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import com.hirelog.api.recommend.domain.RecommendWeights
import com.hirelog.api.recommend.domain.RecommendationBoard
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/** 저장된 점수로 순위표를 만듦. 모델을 부르지 않음 */
@Component
class RecommendationReader(
    private val store: RecommendationStore,
) {
    fun findLatestTime(memberId: Long): LocalDateTime? = store.findLatestTime(memberId)

    fun findWeights(memberId: Long): RecommendWeights = store.findWeights(memberId) ?: RecommendWeights.DEFAULT

    /** 지금의 점수와 비중 */
    fun readLatest(memberId: Long): RecommendationBoard = read(memberId, findLatestTime(memberId), findWeights(memberId))

    /** 목록을 이어 읽을 때 첫 쪽과 같은 순위표를 다시 만듦 */
    fun read(
        memberId: Long,
        asOf: LocalDateTime?,
        weights: RecommendWeights,
    ): RecommendationBoard = RecommendationBoard(asOf, weights, asOf?.let { store.findPredictions(memberId, it) }.orEmpty())
}
