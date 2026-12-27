package com.hirelog.api.incident.infra.persistence.jpa

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.incident.application.port.PipelineRunCommand
import com.hirelog.api.incident.application.port.PipelineRunQuery
import org.springframework.data.domain.PageRequest
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus
import org.springframework.stereotype.Component

@Component
class PipelineRunJpaAdapter(
    private val repository: PipelineRunJpaRepository,
    private val objectMapper: ObjectMapper,
) : PipelineRunQuery,
    PipelineRunCommand {
    override fun findPage(
        jobName: String,
        page: Int,
        size: Int,
    ): PagedResult<PipelineRun> {
        val result = repository.findByJobNameOrderByStartedAtDesc(jobName, PageRequest.of(page, size))
        return PagedResult.of(result.content, page, size, result.totalElements)
    }

    override fun lockNextUnnotifiedSuccess(jobName: String): PipelineRun? = repository.lockNextUnnotifiedSuccess(jobName)

    override fun markNotified(id: Long) = repository.markNotified(id)

    override fun start(jobName: String): Long = repository.start(jobName)

    override fun finish(
        id: Long,
        status: PipelineRunStatus,
        metrics: Map<String, Any?>,
    ) = repository.finish(id, status.name, objectMapper.writeValueAsString(metrics))

    override fun findLast(jobName: String): PipelineRun? = repository.findFirstByJobNameOrderByStartedAtDesc(jobName)

    override fun findLastSucceeded(jobName: String): PipelineRun? =
        repository.findFirstByJobNameAndStatusOrderByStartedAtDesc(jobName, PipelineRunStatus.SUCCEEDED)

    override fun isLastStartOlderThan(
        jobName: String,
        hours: Int,
    ): Boolean? = repository.isLastStartOlderThan(jobName, hours)
}
