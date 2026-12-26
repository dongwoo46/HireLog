package com.hirelog.api.job.application.recovery

import com.hirelog.api.common.application.sse.SseEmitterManager
import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.summary.JobSummaryRequestWriteService
import com.hirelog.api.job.domain.model.JdSummaryProcessing
import com.hirelog.api.notification.application.NotificationWriteService
import com.hirelog.api.notification.domain.type.NotificationType
import org.springframework.stereotype.Component

/** 복구하지 못한 요청을 실패로 바꾸고 요청한 회원에게 알림 */
@Component
class RecoveryFailureNotifier(
    private val requestWriteService: JobSummaryRequestWriteService,
    private val notificationWriteService: NotificationWriteService,
    private val sseEmitterManager: SseEmitterManager,
) {
    fun notifyFailed(processing: JdSummaryProcessing) {
        val requestId = processing.id.toString()
        val memberId = requestWriteService.failRequest(requestId = requestId) ?: return
        val metadata = mapOf("requestId" to requestId, "errorCode" to "RECOVERY_FAILED", "retryable" to false)

        runCatching {
            notificationWriteService.create(
                memberId = memberId,
                type = NotificationType.JOB_SUMMARY_FAILED,
                title = titleOf(processing),
                message = "요청하신 채용공고 분석이 실패했습니다.",
                metadata = metadata,
            )
        }.onFailure {
            log.error(
                "[STUCK_PROCESSING_NOTIFICATION_CREATE_FAILED] processingId={}, memberId={}, error={}",
                processing.id,
                memberId,
                it.message,
                it,
            )
        }
        sseEmitterManager.send(memberId = memberId, eventName = "JOB_SUMMARY_FAILED", data = metadata)
    }

    private fun titleOf(processing: JdSummaryProcessing): String {
        val names = listOf(processing.commandBrandName, processing.commandPositionName)
        return if (names.any { it.isNullOrBlank() }) "채용공고 분석 실패" else "${names.joinToString(" ")} 분석 실패"
    }
}
