package com.hirelog.api.job.application.crawl.view

import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import java.time.LocalDateTime

/** 공고 한 건의 수집 결과. 본문 원본(detail)은 커서 싣지 않음 */
data class CrawlCandidateLog(
    val id: Long,
    val url: String,
    val brandName: String,
    val positionName: String,
    val status: CrawlCandidateStatus,
    val attemptCount: Int,
    val lastError: String?,
    val filterReason: String?,
    val updatedAt: LocalDateTime
) {
    val result: CrawlCandidateResult = CrawlCandidateResult.of(status, attemptCount)
}
