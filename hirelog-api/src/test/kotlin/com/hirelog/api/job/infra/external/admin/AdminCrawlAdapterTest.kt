package com.hirelog.api.job.infra.external.admin

import com.hirelog.api.job.application.crawl.port.AdminCrawlPort.CrawlRunState
import com.hirelog.api.job.application.crawl.port.AdminCrawlPort.StartOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.ClientRequest
import org.springframework.web.reactive.function.client.ClientResponse
import org.springframework.web.reactive.function.client.ExchangeFunction
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono

class AdminCrawlAdapterTest {

    private var captured: ClientRequest? = null

    private fun adapter(body: String, status: HttpStatus = HttpStatus.OK): AdminCrawlAdapter {
        val exchange = ExchangeFunction { request ->
            captured = request
            Mono.just(
                ClientResponse.create(status)
                    .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                    .body(body)
                    .build()
            )
        }
        return AdminCrawlAdapter(WebClient.builder().exchangeFunction(exchange).build())
    }

    @Test
    fun `시작 요청은 POST admin crawl wanted 를 호출하고 STARTED 를 돌려준다`() {
        val result = adapter(
            """{"outcome":"STARTED","state":"RUNNING","retry_after_seconds":0}"""
        ).start()

        assertEquals(HttpMethod.POST, captured?.method())
        assertEquals("/admin/crawl/wanted", captured?.url()?.path)
        assertEquals(StartOutcome.STARTED, result.outcome)
        assertEquals(CrawlRunState.RUNNING, result.state)
        assertEquals(0, result.retryAfterSeconds)
    }

    @Test
    fun `이미 실행 중이면 ALREADY_RUNNING 을 돌려준다`() {
        val result = adapter(
            """{"outcome":"ALREADY_RUNNING","state":"RUNNING","retry_after_seconds":0}"""
        ).start()

        assertEquals(StartOutcome.ALREADY_RUNNING, result.outcome)
    }

    @Test
    fun `최소 간격 안이면 COOLDOWN 과 남은 초를 돌려준다`() {
        val result = adapter(
            """{"outcome":"COOLDOWN","state":"SUCCEEDED","retry_after_seconds":420}"""
        ).start()

        assertEquals(StartOutcome.COOLDOWN, result.outcome)
        assertEquals(CrawlRunState.SUCCEEDED, result.state)
        assertEquals(420, result.retryAfterSeconds)
    }

    @Test
    fun `상태 조회는 GET admin crawl wanted status 를 호출한다`() {
        val status = adapter(
            """{"state":"BLOCKED","exit_code":3,"started_at_millis":1700000000000,
               "finished_at_millis":1700000060000,"retry_after_seconds":300}"""
        ).status()

        assertEquals(HttpMethod.GET, captured?.method())
        assertEquals("/admin/crawl/wanted/status", captured?.url()?.path)
        assertEquals(CrawlRunState.BLOCKED, status.state)
        assertEquals(3, status.exitCode)
        assertEquals(1_700_000_000_000L, status.startedAtMillis)
        assertEquals(1_700_000_060_000L, status.finishedAtMillis)
        assertEquals(300, status.retryAfterSeconds)
    }

    @Test
    fun `시작 전 상태는 IDLE 이고 시각과 종료 코드가 없다`() {
        val status = adapter(
            """{"state":"IDLE","exit_code":null,"started_at_millis":null,
               "finished_at_millis":null,"retry_after_seconds":0}"""
        ).status()

        assertEquals(CrawlRunState.IDLE, status.state)
        assertNull(status.exitCode)
        assertNull(status.startedAtMillis)
        assertNull(status.finishedAtMillis)
    }

    @Test
    fun `알 수 없는 outcome 이면 성공으로 보지 않고 예외를 던진다`() {
        val adapter = adapter(
            """{"outcome":"SOMETHING_NEW","state":"RUNNING","retry_after_seconds":0}"""
        )

        assertThrows<IllegalStateException> { adapter.start() }
    }

    @Test
    fun `알 수 없는 state 이면 성공으로 보지 않고 예외를 던진다`() {
        val adapter = adapter(
            """{"state":"SOMETHING_NEW","exit_code":null,"started_at_millis":null,
               "finished_at_millis":null,"retry_after_seconds":0}"""
        )

        assertThrows<IllegalStateException> { adapter.status() }
    }
}
