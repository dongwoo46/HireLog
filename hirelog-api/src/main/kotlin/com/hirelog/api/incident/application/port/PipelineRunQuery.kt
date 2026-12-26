package com.hirelog.api.incident.application.port

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.incident.domain.PipelineRun

interface PipelineRunQuery {

    fun findLast(jobName: String): PipelineRun?

    fun findLastSucceeded(jobName: String): PipelineRun?

    fun findPage(jobName: String, page: Int, size: Int): PagedResult<PipelineRun>

    /** @return 마지막 시작이 hours 시간보다 오래됐으면 true, 실행 기록이 없으면 null */
    fun isLastStartOlderThan(jobName: String, hours: Int): Boolean?
}
