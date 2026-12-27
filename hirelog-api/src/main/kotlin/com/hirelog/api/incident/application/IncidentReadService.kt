package com.hirelog.api.incident.application

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.incident.application.port.IncidentQuery
import com.hirelog.api.incident.application.port.PipelineRunQuery
import com.hirelog.api.incident.application.view.IncidentOverview
import com.hirelog.api.incident.domain.IncidentStatus
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.SystemIncident
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class IncidentReadService(
    private val incidentQuery: IncidentQuery,
    private val runQuery: PipelineRunQuery
) {

    companion object {
        private const val MAX_PAGE_SIZE = 100
    }

    fun findPage(status: IncidentStatus?, page: Int, size: Int): PagedResult<SystemIncident> {
        require(page >= 0) { "page must be >= 0" }
        require(size in 1..MAX_PAGE_SIZE) { "size must be between 1 and $MAX_PAGE_SIZE" }
        return incidentQuery.findPage(status, page, size)
    }

    fun findRuns(
        page: Int,
        size: Int,
        jobName: String = PipelineRun.WANTED_CRAWL,
    ): PagedResult<PipelineRun> {
        require(jobName in PipelineRun.VISIBLE_JOBS) { "unknown job" }
        require(page >= 0) { "page must be >= 0" }
        require(size in 1..MAX_PAGE_SIZE) { "size must be between 1 and $MAX_PAGE_SIZE" }
        return runQuery.findPage(jobName, page, size)
    }

    fun overview(): IncidentOverview =
        IncidentOverview(
            openCount = incidentQuery.countOpen(),
            lastRun = runQuery.findLast(PipelineRun.WANTED_CRAWL),
            lastSucceededRun = runQuery.findLastSucceeded(PipelineRun.WANTED_CRAWL),
        )
}
