package com.hirelog.api.job.infra.external.admin

import com.fasterxml.jackson.annotation.JsonProperty
import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.crawl.port.AdminCrawlPort
import com.hirelog.api.job.application.crawl.port.AdminCrawlPort.CrawlRunState
import com.hirelog.api.job.application.crawl.port.AdminCrawlPort.StartOutcome
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import java.time.Duration

/**
 * Admin 원티드 수동 수집 어댑터
 *
 * Python 임베딩 서버 /admin/crawl/wanted 동기 호출.
 * Python 은 수집을 백그라운드로 돌리고 바로 응답하므로 timeout 은 짧게 둔다.
 */
@Component
class AdminCrawlAdapter(
    @Qualifier("embeddingWebClient") private val webClient: WebClient
) : AdminCrawlPort {

    companion object {
        private val TIMEOUT = Duration.ofSeconds(10)
    }

    override fun start(): AdminCrawlPort.StartResult {
        val response = webClient.post()
            .uri("/admin/crawl/wanted")
            .retrieve()
            .bodyToMono(StartHttpResponse::class.java)
            .timeout(TIMEOUT)
            .block()
            ?: error("임베딩 서버 수집 시작 응답이 null입니다")

        log.info(
            "[ADMIN_CRAWL_START] outcome={}, state={}, retryAfterSeconds={}",
            response.outcome, response.state, response.retryAfterSeconds
        )

        return AdminCrawlPort.StartResult(
            outcome = parse<StartOutcome>(response.outcome, "outcome"),
            state = parse<CrawlRunState>(response.state, "state"),
            retryAfterSeconds = response.retryAfterSeconds
        )
    }

    override fun status(): AdminCrawlPort.Status {
        val response = webClient.get()
            .uri("/admin/crawl/wanted/status")
            .retrieve()
            .bodyToMono(StatusHttpResponse::class.java)
            .timeout(TIMEOUT)
            .block()
            ?: error("임베딩 서버 수집 상태 응답이 null입니다")

        return AdminCrawlPort.Status(
            state = parse<CrawlRunState>(response.state, "state"),
            exitCode = response.exitCode,
            startedAtMillis = response.startedAtMillis,
            finishedAtMillis = response.finishedAtMillis,
            retryAfterSeconds = response.retryAfterSeconds
        )
    }

    // 계약에 없는 값은 성공으로 대체하지 않고 실패로 드러낸다
    private inline fun <reified E : Enum<E>> parse(value: String, field: String): E =
        enumValues<E>().firstOrNull { it.name == value }
            ?: error("알 수 없는 수집 $field: $value")

    data class StartHttpResponse(
        val outcome: String,
        val state: String,
        @JsonProperty("retry_after_seconds") val retryAfterSeconds: Int
    )

    data class StatusHttpResponse(
        val state: String,
        @JsonProperty("exit_code") val exitCode: Int? = null,
        @JsonProperty("started_at_millis") val startedAtMillis: Long? = null,
        @JsonProperty("finished_at_millis") val finishedAtMillis: Long? = null,
        @JsonProperty("retry_after_seconds") val retryAfterSeconds: Int
    )
}
