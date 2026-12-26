package com.hirelog.api.job.infra.persistence.jpa.repository

import com.hirelog.api.job.domain.model.JobPositionCorrection
import org.springframework.data.jpa.repository.JpaRepository

interface JobPositionCorrectionJpaRepository : JpaRepository<JobPositionCorrection, Long>
