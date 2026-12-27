package com.hirelog.api.recommend.application.feature

import com.hirelog.api.recommend.application.feature.port.RecommendFeatureStore
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 연결 풀이 auto-commit 을 끄고 있어 트랜잭션 없이 쓴 값은 버려짐 */
@Service
class RecommendFeatureWriteService(
    private val store: RecommendFeatureStore,
) {
    /** @return 값이 바뀐 공고 수 */
    @Transactional
    fun save(
        memberId: Long,
        features: Map<Long, RecommendFeature>,
    ): Int = store.upsert(memberId, features)
}
