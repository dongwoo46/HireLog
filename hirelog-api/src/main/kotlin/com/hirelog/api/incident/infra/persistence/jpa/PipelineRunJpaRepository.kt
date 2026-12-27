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

    @Query(
        value = """
        WITH interrupted AS (
            UPDATE pipeline_run SET status = 'FAILED', finished_at = timezone('Asia/Seoul', now())
             WHERE job_name = :jobName AND status = 'RUNNING'
               AND started_at < timezone('Asia/Seoul', now()) - interval '50 minutes'
        )
        INSERT INTO pipeline_run (job_name, status, started_at)
        VALUES (:jobName, 'RUNNING', timezone('Asia/Seoul', now())) RETURNING id
        """,
        nativeQuery = true,
    )
    fun start(
        @Param("jobName") jobName: String,
    ): Long

    @Modifying
    @Query(
        value = """
        UPDATE pipeline_run
           SET status = :status, metrics = CAST(:metrics AS jsonb), finished_at = timezone('Asia/Seoul', now())
         WHERE id = :id
        """,
        nativeQuery = true,
    )
    fun finish(
        @Param("id") id: Long,
        @Param("status") status: String,
        @Param("metrics") metrics: String,
    )

    fun findFirstByJobNameAndStatusOrderByStartedAtDesc(
        jobName: String,
        status: PipelineRunStatus,
    ): PipelineRun?

    @Query(
        value = """
        SELECT max(started_at) < timezone('Asia/Seoul', now()) - make_interval(hours => :hours)
          FROM pipeline_run WHERE job_name = :jobName
        """,
        nativeQuery = true,
    )
    fun isLastStartOlderThan(
        @Param("jobName") jobName: String,
        @Param("hours") hours: Int,
    ): Boolean?
}
