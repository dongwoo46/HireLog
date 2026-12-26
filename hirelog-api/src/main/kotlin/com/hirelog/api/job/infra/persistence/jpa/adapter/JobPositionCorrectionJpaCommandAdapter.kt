package com.hirelog.api.job.infra.persistence.jpa.adapter

import com.hirelog.api.job.application.summary.port.JobPositionCorrectionCommand
import com.hirelog.api.job.domain.model.JobPositionCorrection
import com.hirelog.api.job.infra.persistence.jpa.repository.JobPositionCorrectionJpaRepository
import org.springframework.stereotype.Component

@Component
class JobPositionCorrectionJpaCommandAdapter(
    private val repository: JobPositionCorrectionJpaRepository,
) : JobPositionCorrectionCommand {
    override fun save(correction: JobPositionCorrection) {
        repository.save(correction)
    }
}
