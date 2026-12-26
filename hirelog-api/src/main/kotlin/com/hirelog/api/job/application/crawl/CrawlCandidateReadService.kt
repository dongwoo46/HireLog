package com.hirelog.api.job.application.crawl

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.job.application.crawl.port.CrawlCandidateQuery
import com.hirelog.api.job.application.crawl.view.CrawlCandidateLog
import com.hirelog.api.job.application.crawl.view.CrawlCandidateResult
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class CrawlCandidateReadService(
    private val query: CrawlCandidateQuery
) {
    companion object {
        private const val MAX_PAGE_SIZE = 100
    }

    fun findPage(result: CrawlCandidateResult?, page: Int, size: Int): PagedResult<CrawlCandidateLog> {
        require(page >= 0) { "page must be >= 0" }
        require(size in 1..MAX_PAGE_SIZE) { "size must be between 1 and $MAX_PAGE_SIZE" }
        return query.findLogs(result, page, size)
    }
}
