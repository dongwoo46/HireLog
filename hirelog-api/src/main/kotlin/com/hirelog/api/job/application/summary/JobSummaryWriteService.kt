package com.hirelog.api.job.application.summary

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.brand.domain.Brand
import com.hirelog.api.common.application.outbox.OutboxEventCommand
import com.hirelog.api.common.application.outbox.OutboxEventWriteService
import com.hirelog.api.common.config.properties.LlmProperties
import com.hirelog.api.common.domain.LlmProvider
import com.hirelog.api.common.domain.outbox.AggregateType
import com.hirelog.api.common.domain.outbox.OutboxEvent
import com.hirelog.api.common.logging.log
import org.slf4j.MDC
import com.hirelog.api.job.application.jdsummaryprocessing.port.JdSummaryProcessingCommand
import com.hirelog.api.job.application.jdsummaryprocessing.port.JdSummaryProcessingQuery
import com.hirelog.api.job.application.summary.JobSummaryOutboxConstants.EventType
import com.hirelog.api.job.application.summary.event.JobSummaryRequestEvent
import com.hirelog.api.job.application.summary.payload.JobSummaryOutboxPayload
import com.hirelog.api.job.application.summary.port.JobSummaryCommand
import com.hirelog.api.job.application.summary.view.JobSummaryLlmResult
import com.hirelog.api.job.domain.model.JobSnapshot
import com.hirelog.api.job.domain.model.JobSummary
import com.hirelog.api.job.domain.model.JobSummaryInsight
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
    private val objectMapper: ObjectMapper,
    private val summaryCommand: JobSummaryCommand,
    private val outboxEventWriteService: OutboxEventWriteService,
    private val processingCommand: JdSummaryProcessingCommand,
    private val processingQuery: JdSummaryProcessingQuery,
    private val llmProperties: LlmProperties,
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
        brand: Brand,
        positionId: Long,
        positionName: String,
        brandPositionId: Long,
        brandPositionName: String,
        positionCategoryId: Long,
        positionCategoryName: String,
        llmResult: JobSummaryLlmResult,
        sourceUrl: String?
    ): JobSummary {

        log.info(
            "[JOB_SUMMARY_CREATE_WITH_OUTBOX_START] processingId={}, snapshotId={}, brandId={}, brandName={}, positionId={}, positionName={}, brandPositionId={}, brandPositionName={}, positionCategoryId={}, positionCategoryName={}, sourceUrl={}, llmBrandName={}, llmPositionName={}",
            processingId,
            snapshotId,
            brand.id,
            brand.name,
            positionId,
            positionName,
            brandPositionId,
            brandPositionName,
            positionCategoryId,
            positionCategoryName,
            sourceUrl,
            llmResult.brandName,
            llmResult.positionName,
        )

        try {
            // 1. JobSummary 생성 및 저장
            val summary = buildSummary(
                snapshotId, brand, positionId, positionName,
                brandPositionId, brandPositionName,
                positionCategoryId, positionCategoryName,
                llmResult, sourceUrl
            )
            val savedSummary = try {
                summaryCommand.save(summary)
            } catch (e: DataIntegrityViolationException) {
                if (isDuplicateSnapshotSummaryConstraint(e)) {
                    log.warn(
                        "[JOB_SUMMARY_ALREADY_EXISTS] processingId={}, snapshotId={}",
                        processingId, snapshotId
                    )
                    throw SnapshotAlreadySummarizedException(snapshotId)
                } else {
                    throw e
                }
            }

            // 2. Outbox 이벤트 저장 (동일 트랜잭션)
            saveOutboxEvent(savedSummary)

            // 3. Processing 완료 상태로 전이 (동일 트랜잭션)
            val processing = processingQuery.findById(processingId)
                ?: throw IllegalStateException("Processing not found. id=$processingId")

            processing.markCompleted(savedSummary.id)
            processingCommand.update(processing)

            log.info(
                "[JOB_SUMMARY_CREATE_WITH_OUTBOX_SUCCESS] summaryId={}, processingId={}",
                savedSummary.id, processingId
            )

            // @TransactionalEventListener(AFTER_COMMIT)에 의해 커밋 후 처리
            eventPublisher.publishEvent(
                JobSummaryRequestEvent.Completed(
                    requestId = MDC.get("requestId") ?: processingId.toString(),
                    processingId = processingId.toString(),
                    jobSummaryId = savedSummary.id,
                    brandName = savedSummary.brandName,
                    positionName = savedSummary.positionName,
                    brandPositionName = savedSummary.brandPositionName,
                    positionCategoryName = savedSummary.positionCategoryName
                )
            )

            return savedSummary
        } catch (e: Exception) {
            log.error(
                "[JOB_SUMMARY_CREATE_WITH_OUTBOX_FAILED] processingId={}, snapshotId={}, brandId={}, error={}",
                processingId, snapshotId, brand.id, e.message, e
            )
            throw e
        }
    }

    /**
     * Snapshot 기준으로 이미 존재하는 Summary를 재사용해 Processing을 완료 처리한다.
     * 중복 삽입 충돌 이후 복구 경로에서 idempotent 완료 처리를 위해 사용한다.
     */
    @Transactional
    fun completeWithExistingSummary(processingId: UUID, snapshotId: Long): JobSummary {
        val existingSummary = summaryCommand.findByJobSnapshotId(snapshotId)
            ?: throw IllegalStateException("JobSummary not found for snapshotId=$snapshotId")

        val processing = processingQuery.findById(processingId)
            ?: throw IllegalStateException("Processing not found. id=$processingId")

        processing.markCompleted(existingSummary.id)
        processingCommand.update(processing)

        log.info(
            "[JOB_SUMMARY_COMPLETE_WITH_EXISTING] processingId={}, snapshotId={}, summaryId={}",
            processingId, snapshotId, existingSummary.id
        )

        eventPublisher.publishEvent(
            JobSummaryRequestEvent.Completed(
                requestId = MDC.get("requestId") ?: processingId.toString(),
                processingId = processingId.toString(),
                jobSummaryId = existingSummary.id,
                brandName = existingSummary.brandName,
                positionName = existingSummary.positionName,
                brandPositionName = existingSummary.brandPositionName,
                positionCategoryName = existingSummary.positionCategoryName
            )
        )

        return existingSummary
    }

    /**
     * Admin 전용: Snapshot + JobSummary + Outbox 전체 생성 (단일 트랜잭션)
     *
     * 트랜잭션 정책:
     * - Snapshot, JobSummary, Outbox 모두 같은 트랜잭션
     * - 하나라도 실패 시 전체 롤백 → Orphan 데이터 없음
     */
    @Transactional
    fun createAllForAdmin(
        snapshotCommand: JobSnapshotCommand,
        llmResult: JobSummaryLlmResult,
        brand: Brand,
        positionId: Long,
        positionName: String,
        brandPositionId: Long,
        brandPositionName: String,
        positionCategoryId: Long,
        positionCategoryName: String,
        sourceUrl: String?
    ): JobSummary {

        log.info(
            "[ADMIN_JOB_SUMMARY_CREATE_ALL] brandId={}, brandName='{}'",
            brand.id, brand.name
        )

        try {
            // 1. Snapshot 저장
            val snapshot = snapshotCommand.save()

            // 2. JobSummary 생성 및 저장
            val summary = buildSummary(
                snapshot.id, brand, positionId, positionName,
                brandPositionId, brandPositionName,
                positionCategoryId, positionCategoryName,
                llmResult, sourceUrl
            )
            val savedSummary = summaryCommand.save(summary)

            // 3. Outbox 이벤트 저장 (동일 트랜잭션)
            saveOutboxEvent(savedSummary)

            log.info(
                "[ADMIN_JOB_SUMMARY_CREATE_ALL_SUCCESS] snapshotId={}, summaryId={}",
                snapshot.id, savedSummary.id
            )

            return savedSummary
        } catch (e: Exception) {
            log.error(
                "[ADMIN_JOB_SUMMARY_CREATE_ALL_FAILED] brandId={}, brandName='{}', error={}",
                brand.id, brand.name, e.message, e
            )
            throw e
        }
    }

    /**
     * JobSummary 비활성화 + OpenSearch 삭제 이벤트 발행
     */
    @Transactional
    fun deactivate(summaryId: Long) {
        val summary = summaryCommand.findById(summaryId)
            ?: throw IllegalArgumentException("JobSummary not found. id=$summaryId")

        summary.deactivate()
        summaryCommand.update(summary)

        val outboxEvent = OutboxEvent.occurred(
            aggregateType = AggregateType.JOB_SUMMARY,
            aggregateId = summary.id.toString(),
            eventType = EventType.DELETED,
            payload = """{"id":${summary.id}}"""
        )
        outboxEventWriteService.append(outboxEvent)

        log.info("[JOB_SUMMARY_DEACTIVATED] summaryId={}", summaryId)
    }

    /**
     * JobSummary 재활성화 + OpenSearch 인덱싱 이벤트 발행
     */
    @Transactional
    fun activate(summaryId: Long) {
        val summary = summaryCommand.findById(summaryId)
            ?: throw IllegalArgumentException("JobSummary not found. id=$summaryId")

        summary.activate()
        summaryCommand.update(summary)

        val payload = JobSummaryOutboxPayload.from(summary)
        val outboxEvent = OutboxEvent.occurred(
            aggregateType = AggregateType.JOB_SUMMARY,
            aggregateId = summary.id.toString(),
            eventType = EventType.CREATED,
            payload = objectMapper.writeValueAsString(payload)
        )
        outboxEventWriteService.append(outboxEvent)

        log.info("[JOB_SUMMARY_ACTIVATED] summaryId={}", summaryId)
    }

    private fun buildSummary(
        snapshotId: Long,
        brand: Brand,
        positionId: Long,
        positionName: String,
        brandPositionId: Long,
        brandPositionName: String,
        positionCategoryId: Long,
        positionCategoryName: String,
        llmResult: JobSummaryLlmResult,
        sourceUrl: String?
    ): JobSummary {
        val insight = JobSummaryInsight.create(
            idealCandidate = llmResult.insight.idealCandidate,
            mustHaveSignals = llmResult.insight.mustHaveSignals,
            preparationFocus = llmResult.insight.preparationFocus,
            transferableStrengthsAndGapPlan = llmResult.insight.transferableStrengthsAndGapPlan,
            proofPointsAndMetrics = llmResult.insight.proofPointsAndMetrics,
            storyAngles = llmResult.insight.storyAngles,
            keyChallenges = llmResult.insight.keyChallenges,
            technicalContext = llmResult.insight.technicalContext,
            questionsToAsk = llmResult.insight.questionsToAsk,
            considerations = llmResult.insight.considerations
        )
        val withoutLlm = llmResult.llmProvider == LlmProvider.NONE

        return JobSummary.create(
            jobSnapshotId = snapshotId,
            brandId = brand.id,
            brandName = brand.name,
            companyId = null,
            companyName = null,
            companyDomain = llmResult.companyDomain,
            companySize = llmResult.companySize,
            positionId = positionId,
            positionName = positionName,
            brandPositionId = brandPositionId,
            brandPositionName = brandPositionName,
            positionCategoryId = positionCategoryId,
            positionCategoryName = positionCategoryName,
            careerType = llmResult.careerType,
            careerYears = llmResult.careerYears,
            summaryText = llmResult.summary,
            responsibilities = llmResult.responsibilities,
            requiredQualifications = llmResult.requiredQualifications,
            preferredQualifications = llmResult.preferredQualifications,
            techStack = llmResult.techStack,
            recruitmentProcess = llmResult.recruitmentProcess,
            benefits = llmResult.benefits,
            additionalInfo = llmResult.additionalInfo,
            insight = insight,
            llmProvider = if (withoutLlm) LlmProvider.NONE else llmProperties.provider,
            llmModel = if (withoutLlm) LlmProvider.NONE.name else llmProperties.model,
            sourceUrl = sourceUrl
        )
    }

    private fun saveOutboxEvent(summary: JobSummary) {
        val payload = JobSummaryOutboxPayload.from(summary)
        val outboxEvent = OutboxEvent.occurred(
            aggregateType = AggregateType.JOB_SUMMARY,
            aggregateId = summary.id.toString(),
            eventType = EventType.CREATED,
            payload = objectMapper.writeValueAsString(payload)
        )
        outboxEventWriteService.append(outboxEvent)
        log.info(
            "[JOB_SUMMARY_OUTBOX_APPENDED] summaryId={}, eventType={}",
            summary.id, EventType.CREATED
        )
    }

    private fun isDuplicateSnapshotSummaryConstraint(e: DataIntegrityViolationException): Boolean {
        val message = e.mostSpecificCause.message ?: e.message ?: return false
        return message.contains("uk_job_summary_snapshot_id", ignoreCase = true)
    }
}
