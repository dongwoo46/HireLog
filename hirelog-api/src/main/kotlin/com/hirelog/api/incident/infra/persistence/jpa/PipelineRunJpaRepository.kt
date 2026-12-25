package com.hirelog.api.incident.infra.persistence.jpa

import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface PipelineRunJpaRepository : JpaRepository<PipelineRun, Long> {

    fun findFirstByJobNameOrderByStartedAtDesc(jobName: String): PipelineRun?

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
