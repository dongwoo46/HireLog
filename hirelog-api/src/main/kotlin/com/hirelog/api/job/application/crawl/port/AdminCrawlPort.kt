package com.hirelog.api.job.application.crawl.port

/**
 * Admin 원티드 수동 수집 포트
 *
 * Python 임베딩 서버(/admin/crawl/wanted)에 수집 시작과 상태 조회를 요청한다.
 * 수집은 Python 쪽에서 백그라운드로 돌고, 결과 후보는 crawl_candidate 에 쌓인다.
 */
interface AdminCrawlPort {

    fun start(): StartResult

    fun status(): Status

    enum class StartOutcome {
        /** 수집을 시작했다 */
        STARTED,

        /** 이미 실행 중이라 시작하지 않았다 */
        ALREADY_RUNNING,

        /** 마지막 실행이 끝난 지 얼마 안 돼 시작하지 않았다 */
        COOLDOWN
    }

    enum class CrawlRunState {
        IDLE,
        RUNNING,
        SUCCEEDED,

        /** 원티드가 자동 요청을 차단했다 */
        BLOCKED,
        CONFIG_ERROR,
        FAILED
    }

    data class StartResult(
        val outcome: StartOutcome,
        val state: CrawlRunState,
        val retryAfterSeconds: Int
    )

    data class Status(
        val state: CrawlRunState,
        val exitCode: Int?,
        /** epoch 밀리초. 한 번도 실행하지 않았으면 null */
        val startedAtMillis: Long?,
        val finishedAtMillis: Long?,
        val retryAfterSeconds: Int
    )
}
