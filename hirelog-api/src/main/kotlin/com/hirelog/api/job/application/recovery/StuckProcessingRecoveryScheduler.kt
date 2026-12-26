package com.hirelog.api.job.application.recovery

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.jdsummaryprocessing.port.JdSummaryProcessingCommand
import com.hirelog.api.job.application.jdsummaryprocessing.port.JdSummaryProcessingQuery
import com.hirelog.api.job.application.summary.JobSummaryWriteService
import com.hirelog.api.job.application.summary.SnapshotAlreadySummarizedException
import com.hirelog.api.job.application.summary.pipeline.PostLlmProcessor
import com.hirelog.api.job.application.summary.view.JobSummaryLlmResult
import com.hirelog.api.job.domain.model.JdSummaryProcessing
import com.hirelog.api.job.domain.type.JdSummaryProcessingStatus
import org.slf4j.MDC
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * Stuck Processing 복구 스케줄러
 *
 * 책임:
 * - SUMMARIZING 상태에서 장시간 멈춘 Processing 복구
 * - LLM 결과가 임시 저장되어 있는 경우 Post-LLM 재처리
 *
 * 실행 조건:
 * - status = SUMMARIZING
 * - llmResultJson IS NOT NULL
 * - updatedAt이 STUCK_THRESHOLD_MINUTES 이상 경과
 */
@Component
class StuckProcessingRecoveryScheduler(
    private val processingQuery: JdSummaryProcessingQuery,
    private val processingCommand: JdSummaryProcessingCommand,
    private val summaryWriteService: JobSummaryWriteService,
    private val postProcessor: PostLlmProcessor,
    private val objectMapper: ObjectMapper,
    private val failureNotifier: RecoveryFailureNotifier,
) {
    companion object {
        private const val STUCK_THRESHOLD_MINUTES = 30L
        private const val BATCH_SIZE = 50
    }

    /**
     * 10분마다 Stuck Processing 복구 시도
     *
     * 동작:
     * - SUMMARIZING, POST_LLM_FAILED 상태 중 오래 멈춘 건을 조회한다.
     * - 각 건에 대해 Post-LLM 재처리를 시도한다.
     * - 복구 실패 시 markAsFailedIfExhausted()를 호출해 상태/요청 정리를 수행한다.
     */
    @Scheduled(cron = "0 */30 * * * *")
    fun recoverStuckProcessing() {
        log.debug("[STUCK_PROCESSING_RECOVERY_START]")

        val olderThan = LocalDateTime.now().minusMinutes(STUCK_THRESHOLD_MINUTES)

        val stuckList =
            processingQuery.findStuckWithLlmResult(
                statuses =
                    listOf(
                        JdSummaryProcessingStatus.SUMMARIZING,
                        JdSummaryProcessingStatus.POST_LLM_FAILED,
                    ),
                olderThan = olderThan,
                limit = BATCH_SIZE,
            )

        if (stuckList.isEmpty()) {
            log.info("[STUCK_PROCESSING_RECOVERY_SKIP] No stuck processing found")
            return
        }

        log.debug("[STUCK_PROCESSING_RECOVERY_FOUND] count={}", stuckList.size)

        var successCount = 0
        var failCount = 0

        stuckList.forEach { processing ->
            try {
                recoverSingleProcessing(processing)
                successCount++
            } catch (e: Exception) {
                log.error(
                    "[STUCK_PROCESSING_RECOVERY_FAILED] processingId={}, error={}",
                    processing.id,
                    e.message,
                    e,
                )
                markAsFailedIfExhausted(processing, e)
                failCount++
            }
        }

        log.info(
            "[STUCK_PROCESSING_RECOVERY_COMPLETE] success={}, fail={}",
            successCount,
            failCount,
        )
    }

    private fun recoverSingleProcessing(processing: JdSummaryProcessing) {
        MDC.put("processingId", processing.id.toString())
        try {
            val llmResultJson =
                checkNotNull(processing.llmResultJson) { "llmResultJson is null for processing ${processing.id}" }

            val snapshotId =
                checkNotNull(processing.jobSnapshotId) { "jobSnapshotId is null for processing ${processing.id}" }

            val commandBrandName =
                checkNotNull(processing.commandBrandName) { "commandBrandName is null for processing ${processing.id}" }

            val commandPositionName =
                checkNotNull(processing.commandPositionName) { "commandPositionName is null for processing ${processing.id}" }

            log.info(
                "[STUCK_PROCESSING_RECOVERY_ATTEMPT] processingId={}, snapshotId={}",
                processing.id,
                snapshotId,
            )

            val llmResult = objectMapper.readValue<JobSummaryLlmResult>(llmResultJson)
            val resolved = postProcessor.resolve(llmResult, commandPositionName)

            // 단일 트랜잭션으로 Summary + Outbox + Processing 완료
            try {
                summaryWriteService.createWithOutbox(
                    processingId = processing.id,
                    snapshotId = snapshotId,
                    target = resolved.targetOf(commandPositionName),
                    llmResult = llmResult,
                    sourceUrl = null,
                )
            } catch (e: SnapshotAlreadySummarizedException) {
                log.warn(
                    "[STUCK_PROCESSING_RECOVERY_DUPLICATE] processingId={}, snapshotId={}",
                    processing.id,
                    snapshotId,
                    e,
                )
                summaryWriteService.completeWithExistingSummary(
                    processingId = processing.id,
                    snapshotId = snapshotId,
                )
            }

            log.info(
                "[STUCK_PROCESSING_RECOVERY_SUCCESS] processingId={}",
                processing.id,
            )
        } finally {
            MDC.clear()
        }
    }

    /**
     * 복구 실패 시 FAILED 상태로 전환
     *
     * 정책:
     * - markFailed()는 도메인 규칙상 RECEIVED/SUMMARIZING에서만 허용된다.
     * - POST_LLM_FAILED 등 종결 상태는 markFailed()로 덮어쓰지 않는다.
     * - 상태 전환 여부와 무관하게 JobSummaryRequest는 fail 처리하고 알림을 발송한다.
     */
    @Transactional
    fun markAsFailedIfExhausted(
        processing: JdSummaryProcessing,
        exception: Exception,
    ) {
        if (
            processing.status == JdSummaryProcessingStatus.RECEIVED ||
            processing.status == JdSummaryProcessingStatus.SUMMARIZING
        ) {
            processing.markFailed(
                errorCode = "RECOVERY_FAILED",
                errorMessage = "Stuck recovery failed: ${exception.message}",
            )
            processingCommand.update(processing)
        } else {
            log.warn(
                "[STUCK_PROCESSING_MARK_FAILED_SKIPPED] processingId={}, currentStatus={}",
                processing.id,
                processing.status,
            )
        }

        failureNotifier.notifyFailed(processing)

        log.error(
            "[STUCK_PROCESSING_MARKED_FAILED] processingId={}, brandName={}, positionName={}, errorMessage={}",
            processing.id,
            processing.commandBrandName,
            processing.commandPositionName,
            exception.message,
        )
    }
}
