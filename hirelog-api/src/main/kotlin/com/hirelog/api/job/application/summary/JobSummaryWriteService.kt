package com.hirelog.api.job.application.summary

import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.jdsummaryprocessing.port.JdSummaryProcessingCommand
import com.hirelog.api.job.application.jdsummaryprocessing.port.JdSummaryProcessingQuery
import com.hirelog.api.job.application.summary.event.JobSummaryRequestEvent
import com.hirelog.api.job.application.summary.port.JobSummaryCommand
import com.hirelog.api.job.application.summary.view.JobSummaryLlmResult
import com.hirelog.api.job.domain.model.JobSnapshot
import com.hirelog.api.job.domain.model.JobSummary
import org.slf4j.MDC
import org.springframework.context.ApplicationEventPublisher
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * JobSummary Write Application Service
 *
 * 책임:
 * - JobSummary 생성 + Outbox + Processing 상태를 단일 트랜잭션으로 처리
 * - JobSummary 활성화/비활성화
 * - 원자성 보장: 하나라도 실패 시 전체 롤백
 */
@Service
class JobSummaryWriteService(
    private val summaryCommand: JobSummaryCommand,
    private val summaryFactory: JobSummaryFactory,
    private val outboxPublisher: JobSummaryOutboxPublisher,
    private val processingCommand: JdSummaryProcessingCommand,
    private val processingQuery: JdSummaryProcessingQuery,
    private val eventPublisher: ApplicationEventPublisher,
) {
    /**
     * Snapshot 저장 Command (지연 실행용)
     */
    fun interface JobSnapshotCommand {
        fun save(): JobSnapshot
    }

    /**
     * JobSummary 생성 + Outbox 발행 + Processing 완료 (단일 트랜잭션)
     *
     * 트랜잭션 정책:
     * - 3개 작업이 모두 성공해야 커밋
     * - 하나라도 실패 시 전체 롤백
     * - LLM 결과는 이미 Processing에 임시 저장되어 있으므로 복구 가능
     */
    @Transactional
    fun createWithOutbox(
        processingId: UUID,
        snapshotId: Long,
        target: JobSummaryTarget,
        llmResult: JobSummaryLlmResult,
        sourceUrl: String?,
    ): JobSummary {
        val saved = saveOnce(summaryFactory.create(snapshotId, target, llmResult, sourceUrl))
        outboxPublisher.publishIndexed(saved)
        complete(processingId, saved)
        log.info(
            "[JOB_SUMMARY_CREATE_WITH_OUTBOX_SUCCESS] summaryId={}, processingId={}, snapshotId={}",
            saved.id,
            processingId,
            snapshotId,
        )
        return saved
    }

    private fun saveOnce(summary: JobSummary): JobSummary =
        try {
            summaryCommand.save(summary)
        } catch (e: DataIntegrityViolationException) {
            if (!isDuplicateSnapshotSummaryConstraint(e)) throw e
            log.warn("[JOB_SUMMARY_ALREADY_EXISTS] snapshotId={}", summary.jobSnapshotId, e)
            throw SnapshotAlreadySummarizedException(summary.jobSnapshotId)
        }

    /**
     * Snapshot 기준으로 이미 존재하는 Summary를 재사용해 Processing을 완료 처리한다.
     * 중복 삽입 충돌 이후 복구 경로에서 idempotent 완료 처리를 위해 사용한다.
     */
    @Transactional
    fun completeWithExistingSummary(
        processingId: UUID,
        snapshotId: Long,
    ): JobSummary {
        val existing =
            checkNotNull(summaryCommand.findByJobSnapshotId(snapshotId)) {
                "JobSummary not found for snapshotId=$snapshotId"
            }
        complete(processingId, existing)
        log.info(
            "[JOB_SUMMARY_COMPLETE_WITH_EXISTING] processingId={}, snapshotId={}, summaryId={}",
            processingId,
            snapshotId,
            existing.id,
        )
        return existing
    }

    private fun complete(
        processingId: UUID,
        summary: JobSummary,
    ) {
        val processing =
            checkNotNull(processingQuery.findById(processingId)) { "Processing not found. id=$processingId" }
        processing.markCompleted(summary.id)
        processingCommand.update(processing)

        // @TransactionalEventListener(AFTER_COMMIT)에 의해 커밋 후 처리
        eventPublisher.publishEvent(
            JobSummaryRequestEvent.Completed(
                requestId = MDC.get("requestId") ?: processingId.toString(),
                processingId = processingId.toString(),
                jobSummaryId = summary.id,
                brandName = summary.brandName,
                positionName = summary.positionName,
                brandPositionName = summary.brandPositionName,
                positionCategoryName = summary.positionCategoryName,
            ),
        )
    }

    /**
     * Admin·수집 공고용: Snapshot + JobSummary + Outbox 전체 생성 (단일 트랜잭션)
     *
     * 하나라도 실패 시 전체 롤백 → Orphan 데이터 없음
     */
    @Transactional
    fun createAllForAdmin(
        snapshotCommand: JobSnapshotCommand,
        target: JobSummaryTarget,
        llmResult: JobSummaryLlmResult,
        sourceUrl: String?,
    ): JobSummary {
        val snapshot = snapshotCommand.save()
        val saved = summaryCommand.save(summaryFactory.create(snapshot.id, target, llmResult, sourceUrl))
        outboxPublisher.publishIndexed(saved)
        log.info("[ADMIN_JOB_SUMMARY_CREATE_ALL_SUCCESS] snapshotId={}, summaryId={}", snapshot.id, saved.id)
        return saved
    }

    /**
     * JobSummary 비활성화 + OpenSearch 삭제 이벤트 발행
     */
    @Transactional
    fun deactivate(summaryId: Long) {
        val summary = load(summaryId)
        summary.deactivate()
        summaryCommand.update(summary)
        outboxPublisher.publishDeleted(summary)
        log.info("[JOB_SUMMARY_DEACTIVATED] summaryId={}", summaryId)
    }

    /**
     * JobSummary 재활성화 + OpenSearch 인덱싱 이벤트 발행
     */
    @Transactional
    fun activate(summaryId: Long) {
        val summary = load(summaryId)
        summary.activate()
        summaryCommand.update(summary)
        outboxPublisher.publishIndexed(summary)
        log.info("[JOB_SUMMARY_ACTIVATED] summaryId={}", summaryId)
    }

    private fun load(summaryId: Long): JobSummary =
        requireNotNull(summaryCommand.findById(summaryId)) { "JobSummary not found. id=$summaryId" }

    private fun isDuplicateSnapshotSummaryConstraint(e: DataIntegrityViolationException): Boolean {
        val message = e.mostSpecificCause.message ?: e.message
        return message?.contains("uk_job_summary_snapshot_id", ignoreCase = true) == true
    }
}
