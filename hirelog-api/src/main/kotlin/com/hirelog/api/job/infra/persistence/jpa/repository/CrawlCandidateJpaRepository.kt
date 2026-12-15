package com.hirelog.api.job.infra.persistence.jpa.repository

import com.hirelog.api.job.domain.model.CrawlCandidate
import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface CrawlCandidateJpaRepository : JpaRepository<CrawlCandidate, Long> {

    @Query("select c.id from CrawlCandidate c where c.status = :status order by c.id")
    fun findIdsByStatus(
        @Param("status") status: CrawlCandidateStatus,
        pageable: Pageable
    ): List<Long>

    @Query(
        value = "SELECT * FROM crawl_candidate WHERE id = :id AND status = :status FOR UPDATE SKIP LOCKED",
        nativeQuery = true
    )
    fun findByIdAndStatusForUpdateSkipLocked(
        @Param("id") id: Long,
        @Param("status") status: String
    ): CrawlCandidate?
}
