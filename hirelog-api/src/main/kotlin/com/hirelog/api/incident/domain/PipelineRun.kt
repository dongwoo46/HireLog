package com.hirelog.api.incident.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.Immutable
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime

/**
 * 수집 실행 기록 한 건. 쓰는 쪽은 수집기(Python)뿐
 */
@Entity
@Immutable
@Table(name = "pipeline_run")
class PipelineRun protected constructor(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Column(name = "job_name", nullable = false, length = 50)
    val jobName: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    val status: PipelineRunStatus,

    @Column(name = "started_at", nullable = false)
    val startedAt: LocalDateTime,

    @Column(name = "finished_at")
    val finishedAt: LocalDateTime?,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metrics", nullable = false, columnDefinition = "jsonb")
    val metrics: Map<String, Any?>,

    @Column(name = "notified_at")
    val notifiedAt: LocalDateTime? = null
) {

    companion object {
        /** 수집기의 run_repository.JOB_NAME 과 같은 값 */
        const val WANTED_CRAWL = "wanted-crawl"
    }
}
