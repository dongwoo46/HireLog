package com.hirelog.api.recommend.application.compute

import com.hirelog.api.notification.application.port.NotificationCommand
import com.hirelog.api.notification.domain.model.Notification
import com.hirelog.api.notification.domain.type.NotificationReferenceType
import com.hirelog.api.notification.domain.type.NotificationType
import com.hirelog.api.recommend.application.compute.port.RecommendRequestStore
import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 요청 하나 = 트랜잭션 하나. 사이트 알림과 알림 표시를 함께 커밋해 요청마다 한 번만 알림 */
@Service
class RecommendRequestWriteService(
    private val store: RecommendRequestStore,
    private val rankingStore: RecommendationStore,
    private val notificationCommand: NotificationCommand,
) {
    @Transactional
    fun add(memberId: Long) = store.add(memberId, rankingStore.findLatestTime(memberId))

    /** @return 알린 회원. 알릴 요청이 없으면 null */
    @Transactional
    fun notifyNext(): Long? {
        val request = store.lockNextUnnotified() ?: return null
        val (title, message) = textOf(request)
        notificationCommand.save(
            Notification.create(
                memberId = request.memberId,
                type = NotificationType.RECOMMEND_COMPUTED,
                title = title,
                message = message,
                referenceType = NotificationReferenceType.RECOMMENDATION,
            ),
        )
        store.markNotified(request.memberId)
        return request.memberId
    }

    private fun textOf(request: RecommendRequest): Pair<String, String> {
        val isChanged = rankingStore.findLatestTime(request.memberId) != request.rankedBefore
        val isFailed = request.status == RecommendRequestStatus.FAILED
        return when {
            isFailed && isChanged -> "추천을 끝까지 계산하지 못했어요" to "계산한 만큼은 순위에 반영했어요. 다시 눌러 주세요."
            isFailed -> "추천을 계산하지 못했어요" to "지금 순위는 마지막 계산이에요. 다시 눌러 주세요."
            isChanged -> "추천 순위를 새로 계산했어요" to "추천순 목록에서 새 순위를 볼 수 있어요."
            else -> "추천 계산이 끝났어요" to "새로 바뀐 점수가 없어요."
        }
    }
}
