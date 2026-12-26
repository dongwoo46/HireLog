package com.hirelog.api.incident.application.view

import com.hirelog.api.incident.domain.PipelineRun

data class IncidentOverview(
    val openCount: Long,
    val lastRun: PipelineRun?,
    val lastSucceededRun: PipelineRun?
)
