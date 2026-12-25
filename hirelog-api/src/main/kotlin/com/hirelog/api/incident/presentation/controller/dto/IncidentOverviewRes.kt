package com.hirelog.api.incident.presentation.controller.dto

import com.hirelog.api.incident.application.view.IncidentOverview
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus
import java.time.LocalDateTime

data class IncidentOverviewRes(
    val openCount: Long,
    val lastRun: RunRes?,
    val lastSucceededAt: LocalDateTime?
) {

    data class RunRes(
        val status: PipelineRunStatus,
        val startedAt: LocalDateTime,
        val finishedAt: LocalDateTime?,
        val metrics: Map<String, Any?>
    ) {
        companion object {
            fun from(run: PipelineRun) = RunRes(run.status, run.startedAt, run.finishedAt, run.metrics)
        }
    }

    companion object {
        fun from(overview: IncidentOverview) = IncidentOverviewRes(
            openCount = overview.openCount,
            lastRun = overview.lastRun?.let { RunRes.from(it) },
            lastSucceededAt = overview.lastSucceededRun?.finishedAt
        )
    }
}
