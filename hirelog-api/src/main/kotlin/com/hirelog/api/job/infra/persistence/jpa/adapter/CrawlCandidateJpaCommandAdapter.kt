package com.hirelog.api.job.infra.persistence.jpa.adapter

import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import com.hirelog.api.job.domain.model.CrawlCandidate
import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import com.hirelog.api.job.infra.persistence.jpa.repository.CrawlCandidateJpaRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime

@Component
class CrawlCandidateJpaCommandAdapter(
    private val repository: CrawlCandidateJpaRepository,
) : CrawlCandidateCommand {
    companion object {
        private val RETRY_INTERVAL = Duration.ofHours(12)
    }

    override fun save(candidate: CrawlCandidate): CrawlCandidate = repository.save(candidate)

    override fun findById(id: Long): CrawlCandidate? = repository.findById(id).orElse(null)

    override fun findByUrl(url: String): CrawlCandidate? = repository.findByUrl(url)

    override fun findPendingIds(limit: Int): List<Long> {
        require(limit in 1..100) { "limit must be in 1..100" }
        return repository.findIdsToSubmit(
            CrawlCandidateStatus.PENDING,
            CrawlCandidate.ALERT_ATTEMPTS,
            LocalDateTime.now().minus(RETRY_INTERVAL),
            PageRequest.of(0, limit),
        )
    }

    override fun findPendingForSubmit(id: Long): CrawlCandidate? =
        repository.findByIdAndStatusForUpdateSkipLocked(id, CrawlCandidateStatus.PENDING.name)
}
