package com.hirelog.api.job.application.summary.port

import com.hirelog.api.job.domain.model.JobPositionCorrection

interface JobPositionCorrectionCommand {
    fun save(correction: JobPositionCorrection)
}
