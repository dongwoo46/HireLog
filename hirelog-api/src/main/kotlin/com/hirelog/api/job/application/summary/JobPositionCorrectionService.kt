package com.hirelog.api.job.application.summary

import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.summary.port.JobPositionCorrectionCommand
import com.hirelog.api.job.application.summary.port.JobSummaryCommand
import com.hirelog.api.job.domain.model.JobPositionCorrection
import com.hirelog.api.job.domain.model.JobSummary
import com.hirelog.api.position.application.port.PositionCommand
import com.hirelog.api.position.domain.Position
import com.hirelog.api.position.domain.PositionStatus
import com.hirelog.api.relation.application.brandposition.BrandPositionWriteService
import com.hirelog.api.relation.application.memberjobsummary.MemberJobSummaryCommand
import com.hirelog.api.relation.domain.type.BrandPositionSource
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 관리자가 공고의 직무를 고치는 Service
 *
 * 트랜잭션 정책:
 * - 이력, 공고, 회원이 저장한 사본, 색인 이벤트를 함께 커밋
 */
@Service
class JobPositionCorrectionService(
    private val summaryCommand: JobSummaryCommand,
    private val positionCommand: PositionCommand,
    private val brandPositionWriteService: BrandPositionWriteService,
    private val correctionCommand: JobPositionCorrectionCommand,
    private val memberJobSummaryCommand: MemberJobSummaryCommand,
    private val outboxPublisher: JobSummaryOutboxPublisher,
) {
    @Transactional
    fun correct(
        summaryId: Long,
        positionId: Long,
        correctedBy: Long,
    ) {
        val summary = summaryCommand.findById(summaryId) ?: throw EntityNotFoundException("JobSummary", summaryId)
        val position = positionCommand.findById(positionId) ?: throw EntityNotFoundException("Position", positionId)
        require(position.status == PositionStatus.ACTIVE) { "Position is not active. id=$positionId" }
        if (summary.positionId == position.id) return

        correctionCommand.save(JobPositionCorrection.create(summary, position.id, correctedBy))
        summary.changePosition(position.id, position.name, position.category.id, position.category.name)
        summary.changeBrandPosition(brandPositionIdOf(summary, position))
        summaryCommand.update(summary)
        memberJobSummaryCommand.updatePosition(summary.id, position.name, position.category.name)
        // 비활성 공고를 색인하면 숨긴 공고가 검색에 다시 나옴
        if (summary.isActive) outboxPublisher.publishIndexed(summary)
        log.info("[JOB_POSITION_CORRECTED] summaryId={}, positionId={}, memberId={}", summaryId, positionId, correctedBy)
    }

    private fun brandPositionIdOf(
        summary: JobSummary,
        position: Position,
    ): Long =
        brandPositionWriteService
            .getOrCreate(
                brandId = summary.brandId,
                positionId = position.id,
                displayName = summary.brandPositionName.take(MAX_DISPLAY_NAME_LENGTH),
                source = BrandPositionSource.ADMIN,
            ).id

    companion object {
        // brand_position.display_name VARCHAR(200)
        private const val MAX_DISPLAY_NAME_LENGTH = 200
    }
}
