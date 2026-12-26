package com.hirelog.api.incident.infra.persistence.jpa

import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface PipelineRunJpaRepository : JpaRepository<PipelineRun, Long> {

    fun findFirstByJobNameOrderByStartedAtDesc(jobName: String): PipelineRun?

    fun findByJobNameOrderByStartedAtDesc(jobName: String, pageable: Pageable): Page<PipelineRun>

    @Query(
        value = """
        SELECT * FROM pipeline_run
         WHERE job_name = :jobName AND status = 'SUCCEEDED' AND notified_at IS NULL
         ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED
        """,
        nativeQuery = true
    )
    fun lockNextUnnotifiedSuccess(@Param("jobName") jobName: String): PipelineRun?

    @Modifying
    @Query(
        value = "UPDATE pipeline_run SET notified_at = timezone('Asia/Seoul', now()) WHERE id = :id",
        nativeQuery = true
    )
    fun markNotified(@Param("id") id: Long)

    fun findFirstByJobNameAndStatusOrderByStartedAtDesc(jobName: String, status: PipelineRunStatus): PipelineRun?

    @Query(
        value = """
        SELECT max(started_at) < timezone('Asia/Seoul', now()) - make_interval(hours => :hours)
          FROM pipeline_run WHERE job_name = :jobName
        """,
        nativeQuery = true
    )
    fun isLastStartOlderThan(@Param("jobName") jobName: String, @Param("hours") hours: Int): Boolean?
}
