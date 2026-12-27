package com.hirelog.api.job.application.summary.port

import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult

/** 검색 색인에서 공고를 찾음 */
interface JobSearchPort {
    fun search(query: JobSummarySearchQuery): JobSummarySearchResult

    /** 조건에 맞는 공고의 번호 전부. 최근 10,000건까지 */
    fun findIds(query: JobSummarySearchQuery): List<Long>

    fun searchTechStacks(
        keyword: String?,
        size: Int,
    ): List<String>
}
