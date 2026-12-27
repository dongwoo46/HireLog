package com.hirelog.api.recommend.application.ranking

import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import com.hirelog.api.recommend.domain.RecommendWeights
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class RecommendWeightService(
    private val store: RecommendationStore,
) {
    @Transactional(readOnly = true)
    fun get(memberId: Long): RecommendWeights = store.findWeights(memberId) ?: RecommendWeights.DEFAULT

    @Transactional
    fun save(
        memberId: Long,
        weights: RecommendWeights,
    ) = store.saveWeights(memberId, weights)
}
