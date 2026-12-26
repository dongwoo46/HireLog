package com.hirelog.api.job.presentation.controller.dto.response

import com.hirelog.api.job.application.crawl.port.AdminCrawlPort
import com.hirelog.api.job.application.crawl.view.CrawlCandidateLog
import com.hirelog.api.job.application.crawl.view.CrawlCandidateResult
import java.time.LocalDateTime

data class AdminCrawlCandidateRes(
    val id: Long,
    val url: String,
    val brandName: String,
    val positionName: String,
    val result: CrawlCandidateResult,
    val attemptCount: Int,
    val lastError: String?,
    val filterReason: String?,
    val updatedAt: LocalDateTime
) {
    companion object {
        fun from(log: CrawlCandidateLog) = AdminCrawlCandidateRes(
            id = log.id,
            url = log.url,
            brandName = log.brandName,
            positionName = log.positionName,
            result = log.result,
            attemptCount = log.attemptCount,
            lastError = log.lastError,
            filterReason = log.filterReason,
            updatedAt = log.updatedAt
        )
    }
}

data class AdminCrawlStartRes(
    val outcome: String,
    val state: String,
    val retryAfterSeconds: Int
) {
    companion object {
        fun from(result: AdminCrawlPort.StartResult) = AdminCrawlStartRes(
            outcome = result.outcome.name,
            state = result.state.name,
            retryAfterSeconds = result.retryAfterSeconds
        )
    }
}

data class AdminCrawlStatusRes(
    val state: String,
    val exitCode: Int?,
    val startedAtMillis: Long?,
    val finishedAtMillis: Long?,
    val retryAfterSeconds: Int
) {
    companion object {
        fun from(status: AdminCrawlPort.Status) = AdminCrawlStatusRes(
            state = status.state.name,
            exitCode = status.exitCode,
            startedAtMillis = status.startedAtMillis,
            finishedAtMillis = status.finishedAtMillis,
            retryAfterSeconds = status.retryAfterSeconds
        )
    }
}
