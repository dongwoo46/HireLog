package com.hirelog.api.job.application.summary.port

import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult

/** 검색 색인에서 공고를 찾음 */
interface JobSearchPort {
    fun search(query: JobSummarySearchQuery): JobSummarySearchResult

    fun searchTechStacks(
        keyword: String?,
        size: Int,
    ): List<String>
}
