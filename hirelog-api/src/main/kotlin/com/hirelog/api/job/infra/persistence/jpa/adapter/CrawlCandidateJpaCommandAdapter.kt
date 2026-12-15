package com.hirelog.api.job.infra.persistence.jpa.adapter

import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import com.hirelog.api.job.domain.model.CrawlCandidate
import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import com.hirelog.api.job.infra.persistence.jpa.repository.CrawlCandidateJpaRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Component

@Component
class CrawlCandidateJpaCommandAdapter(
    private val repository: CrawlCandidateJpaRepository
) : CrawlCandidateCommand {

    override fun save(candidate: CrawlCandidate): CrawlCandidate =
        repository.save(candidate)

    override fun findById(id: Long): CrawlCandidate? =
        repository.findById(id).orElse(null)

    override fun findPendingIds(limit: Int): List<Long> {
        require(limit in 1..100) { "limit must be in 1..100" }
        return repository.findIdsByStatus(CrawlCandidateStatus.PENDING, PageRequest.of(0, limit))
    }

    override fun findPendingForSubmit(id: Long): CrawlCandidate? =
        repository.findByIdAndStatusForUpdateSkipLocked(id, CrawlCandidateStatus.PENDING.name)
}
