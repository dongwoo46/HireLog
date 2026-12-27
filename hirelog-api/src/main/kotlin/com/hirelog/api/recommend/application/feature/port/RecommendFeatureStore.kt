package com.hirelog.api.recommend.application.feature.port

import com.hirelog.api.recommend.application.feature.FeaturePosting
import com.hirelog.api.recommend.application.feature.RecommendFeature

interface RecommendFeatureStore {
    /** 활성 공고 전부. 마감 공고도 평점 학습에 씀 */
    fun findPostings(): List<FeaturePosting>

    /** 커리어 파일을 올린 회원 */
    fun findMemberIds(): List<Long>

    /** @return 값이 바뀐 공고 수 */
    fun upsert(
        memberId: Long,
        features: Map<Long, RecommendFeature>,
    ): Int
}
