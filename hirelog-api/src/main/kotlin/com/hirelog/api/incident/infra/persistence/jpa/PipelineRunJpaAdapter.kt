package com.hirelog.api.incident.infra.persistence.jpa

import com.hirelog.api.incident.application.port.PipelineRunQuery
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus
import org.springframework.stereotype.Component

@Component
class PipelineRunJpaAdapter(
    private val repository: PipelineRunJpaRepository
) : PipelineRunQuery {

    override fun findLast(jobName: String): PipelineRun? =
        repository.findFirstByJobNameOrderByStartedAtDesc(jobName)

    override fun findLastSucceeded(jobName: String): PipelineRun? =
        repository.findFirstByJobNameAndStatusOrderByStartedAtDesc(jobName, PipelineRunStatus.SUCCEEDED)

    override fun isLastStartOlderThan(jobName: String, hours: Int): Boolean? =
        repository.isLastStartOlderThan(jobName, hours)
}
