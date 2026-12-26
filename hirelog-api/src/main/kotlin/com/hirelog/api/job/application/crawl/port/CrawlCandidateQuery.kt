package com.hirelog.api.job.application.crawl.port

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.job.application.crawl.view.CrawlCandidateLog
import com.hirelog.api.job.application.crawl.view.CrawlCandidateResult

interface CrawlCandidateQuery {

    /** 최근에 처리한 순. result 가 null 이면 전체 */
    fun findLogs(result: CrawlCandidateResult?, page: Int, size: Int): PagedResult<CrawlCandidateLog>
}
