package com.hirelog.api.recommend.application.compute

import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.recommend.application.compute.port.RecommendRequestStore
import com.hirelog.api.recommend.application.feature.RecommendFeatureScheduler
import com.hirelog.api.recommend.application.profile.port.CareerProfileStore
import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import org.springframework.stereotype.Service

/** «지금 계산». 점수는 수집기(Python)가 매기므로 재료를 새로 만들고 요청만 남김 */
@Service
class RecommendComputeService(
    private val profileStore: CareerProfileStore,
    private val requestStore: RecommendRequestStore,
    private val rankingStore: RecommendationStore,
    private val writeService: RecommendRequestWriteService,
    private val features: RecommendFeatureScheduler,
) {
    /** 재료 계산이 회원마다 따로 커밋해 트랜잭션으로 묶지 않음. 재료를 커밋한 다음 요청을 남겨야 수집기가 새 값을 읽음 */
    fun request(memberId: Long): RecommendComputeView {
        if (profileStore.findStatus(memberId) == null) throw BusinessException(BusinessErrorCode.CAREER_PROFILE_REQUIRED)
        if (requestStore.find(memberId)?.status?.isActive != true) {
            features.refresh()
            writeService.add(memberId)
        }
        return read(memberId)
    }

    fun read(memberId: Long): RecommendComputeView {
        val hasProfile = profileStore.findStatus(memberId) != null
        // 순위를 먼저 읽으면 그 사이 끝난 요청이 «바뀐 점수 없음» 으로 보임
        val request = requestStore.find(memberId)
        val rankedUntil = rankingStore.findLatestTime(memberId)
        if (request == null) return RecommendComputeView(hasProfile, rankedUntil = rankedUntil)
        val isRunning = request.status == RecommendRequestStatus.RUNNING
        return RecommendComputeView(
            hasProfile = hasProfile,
            status = request.status,
            requestedAt = request.requestedAt,
            finishedAt = request.finishedAt,
            isDelayed = request.isDelayed,
            isChanged = rankedUntil != request.rankedBefore,
            rankedUntil = rankedUntil,
            progress = if (isRunning) requestStore.findProgress(memberId) else null,
        )
    }
}
