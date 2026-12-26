package com.hirelog.api.job.domain.model

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDateTime

/** 관리자가 공고의 직무를 고친 기록. 저장 뒤 바꾸지 않음 */
@Entity
@Table(name = "job_position_correction")
class JobPositionCorrection private constructor(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,
    @Column(name = "job_summary_id", nullable = false, updatable = false)
    val jobSummaryId: Long,
    @Column(name = "from_position_id", nullable = false, updatable = false)
    val fromPositionId: Long,
    @Column(name = "to_position_id", nullable = false, updatable = false)
    val toPositionId: Long,
    @Column(name = "corrected_by", nullable = false, updatable = false)
    val correctedBy: Long,
    @Column(name = "created_at", nullable = false, updatable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),
) {
    companion object {
        fun create(
            summary: JobSummary,
            toPositionId: Long,
            correctedBy: Long,
        ): JobPositionCorrection {
            require(summary.positionId != toPositionId) { "position is not changed. id=$toPositionId" }
            return JobPositionCorrection(
                jobSummaryId = summary.id,
                fromPositionId = summary.positionId,
                toPositionId = toPositionId,
                correctedBy = correctedBy,
            )
        }
    }
}
