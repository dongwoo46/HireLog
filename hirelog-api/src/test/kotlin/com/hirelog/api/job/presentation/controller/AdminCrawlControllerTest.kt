package com.hirelog.api.job.presentation.controller

import com.hirelog.api.job.application.crawl.port.AdminCrawlPort
import com.hirelog.api.job.application.crawl.port.AdminCrawlPort.CrawlRunState
import com.hirelog.api.job.application.crawl.port.AdminCrawlPort.StartOutcome
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AdminCrawlControllerTest {

    private val port = mockk<AdminCrawlPort>()
    private val controller = AdminCrawlController(port, mockk())

    @Test
    fun `수집 시작 결과를 응답으로 옮긴다`() {
        every { port.start() } returns AdminCrawlPort.StartResult(
            outcome = StartOutcome.COOLDOWN,
            state = CrawlRunState.SUCCEEDED,
            retryAfterSeconds = 420
        )

        val body = controller.startWanted().body!!

        assertEquals("COOLDOWN", body.outcome)
        assertEquals("SUCCEEDED", body.state)
        assertEquals(420, body.retryAfterSeconds)
        verify(exactly = 1) { port.start() }
    }

    @Test
    fun `상태 조회 결과를 응답으로 옮긴다`() {
        every { port.status() } returns AdminCrawlPort.Status(
            state = CrawlRunState.BLOCKED,
            exitCode = 3,
            startedAtMillis = 1_700_000_000_000L,
            finishedAtMillis = 1_700_000_060_000L,
            retryAfterSeconds = 300
        )

        val body = controller.wantedStatus().body!!

        assertEquals("BLOCKED", body.state)
        assertEquals(3, body.exitCode)
        assertEquals(1_700_000_000_000L, body.startedAtMillis)
        assertEquals(1_700_000_060_000L, body.finishedAtMillis)
        assertEquals(300, body.retryAfterSeconds)
    }

    @Test
    fun `시작 전 상태는 시각과 종료 코드가 null 로 나간다`() {
        every { port.status() } returns AdminCrawlPort.Status(
            state = CrawlRunState.IDLE,
            exitCode = null,
            startedAtMillis = null,
            finishedAtMillis = null,
            retryAfterSeconds = 0
        )

        val body = controller.wantedStatus().body!!

        assertEquals("IDLE", body.state)
        assertNull(body.exitCode)
        assertNull(body.startedAtMillis)
    }
}
