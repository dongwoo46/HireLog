package com.hirelog.api.job.presentation.controller.dto.request

import jakarta.validation.constraints.Positive

data class JobSummaryPositionReq(
    @field:Positive
    val positionId: Long,
)
