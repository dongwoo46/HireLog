package com.hirelog.api.recommend.application.feature.port

import com.hirelog.api.recommend.application.feature.FeaturePosting
import com.hirelog.api.recommend.application.feature.RecommendFeature

interface RecommendFeatureStore {
    /** 활성 공고 전부. 마감 공고도 평점 학습에 씀 */
    fun findPostings(): List<FeaturePosting>

    /** 커리어 파일을 올린 회원. 정지하거나 탈퇴한 회원은 뺌 */
    fun findMemberIds(): List<Long>

    /** 저장된 값이 어느 회사 것인지. 공고 번호 → 회사 번호(모르면 null) */
    fun findCompanyIds(memberId: Long): Map<Long, Long?>

    /** @return 값이 바뀐 공고 수 */
    fun upsert(
        memberId: Long,
        features: Map<Long, RecommendFeature>,
    ): Int
}
