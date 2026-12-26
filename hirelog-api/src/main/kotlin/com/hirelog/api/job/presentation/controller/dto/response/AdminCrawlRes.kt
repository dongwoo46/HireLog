package com.hirelog.api.job.presentation.controller.dto.response

import com.hirelog.api.job.application.crawl.port.AdminCrawlPort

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
