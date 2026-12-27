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
 * 정기 작업의 실행 기록 한 건. 수집기(Python)와 PipelineRunWriteService 가 SQL 로 씀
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

        /** 추천에 쓸 회사 값과 비교값 계산. Spring 이 씀 */
        const val RECOMMEND_FEATURE = "recommend-feature"

        /** 공고의 줄별 벡터 계산. 수집기의 vector_runner.JOB_NAME 과 같은 값 */
        const val RECOMMEND_VECTOR = "recommend-vector"

        /** 공고의 추천 점수 계산. 수집기의 score_job.JOB_NAME 과 같은 값 */
        const val RECOMMEND_SCORE = "recommend-score"

        /** 관리자가 볼 수 있는 작업 */
        val VISIBLE_JOBS = setOf(WANTED_CRAWL, RECOMMEND_FEATURE, RECOMMEND_VECTOR, RECOMMEND_SCORE)
    }
}
