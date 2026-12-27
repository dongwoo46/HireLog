package com.hirelog.api.recommend.application.ranking

import com.hirelog.api.recommend.domain.PostingReason
import com.hirelog.api.recommend.domain.PostingScore
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendLevel
import com.hirelog.api.recommend.domain.RecommendationBoard

/** 공고 하나의 추천 단계와 이유. 본인에게만 응답 */
data class RecommendationView(
    val level: RecommendLevel?,
    /** 0~1. 가운데는 0.5 */
    val total: Double,
    /** 카테고리 12개. 순서는 RecommendCategory */
    val categories: List<CategoryScoreView>,
    /** 지금 지원할 만한지와 모자란 것 */
    val readiness: Map<String, Any?>,
) {
    companion object {
        fun of(
            board: RecommendationBoard,
            posting: PostingScore,
            reason: PostingReason,
        ): RecommendationView {
            val effects = board.effectsOf(posting)
            return RecommendationView(
                level = board.levelOf(posting.jobSummaryId),
                total = board.totalOf(posting.jobSummaryId),
                categories =
                    RecommendCategory.entries.map {
                        CategoryScoreView(it, posting.scores[it], effects[it] ?: 0.0, reason.evidence[it].orEmpty())
                    },
                readiness = reason.readiness,
            )
        }
    }
}

data class CategoryScoreView(
    val category: RecommendCategory,
    /** 직군 안의 순위(0~1). 모르면 null */
    val score: Double?,
    /** 종합을 올리거나 내린 만큼 */
    val effect: Double,
    val evidence: Map<String, Any?>,
)
