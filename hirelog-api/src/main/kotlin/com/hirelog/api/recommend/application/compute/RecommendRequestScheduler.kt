package com.hirelog.api.recommend.application.compute

import com.hirelog.api.common.application.sse.SseEmitterManager
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.recommend.application.compute.port.RecommendRequestStore
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** 끝난 «지금 계산» 을 회원에게 알리고, 처리되지 않는 요청을 장애로 알림 */
@Component
class RecommendRequestScheduler(
    private val writeService: RecommendRequestWriteService,
    private val store: RecommendRequestStore,
    private val incidents: IncidentWriteService,
    private val sse: SseEmitterManager,
) {
    companion object {
        /** 화면이 받으면 알림을 다시 읽음 */
        const val FINISHED_EVENT = "RECOMMEND_COMPUTED"
        private const val MAX_NOTIFY_PER_RUN = 20
    }

    @Scheduled(cron = "*/10 * * * * *")
    fun notifyFinished() {
        repeat(MAX_NOTIFY_PER_RUN) {
            val memberId = writeService.notifyNext() ?: return
            sse.send(memberId, FINISHED_EVENT, emptyMap<String, Any>())
        }
    }

    @Scheduled(cron = "20 * * * * *")
    fun checkDelayed() {
        if (store.hasDelayed()) {
            incidents.raise(
                IncidentKind.RECOMMEND_REQUEST_DELAYED,
                "«지금 계산» 을 눌렀는데 추천 계산이 시작되거나 끝나지 않아요. 수집기가 꺼졌을 수 있어요.",
            )
        } else {
            incidents.resolveAutomatically(IncidentKind.RECOMMEND_REQUEST_DELAYED)
        }
    }
}
