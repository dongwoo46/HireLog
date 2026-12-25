package com.hirelog.api.incident.application

import com.hirelog.api.common.infra.mail.EmailSender
import com.hirelog.api.incident.application.port.PipelineRunQuery
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.SystemIncident
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("IncidentScheduler 테스트")
class IncidentSchedulerTest {

    private val notifyService = mockk<IncidentNotifyService>()
    private val writeService = mockk<IncidentWriteService>(relaxed = true)
    private val runQuery = mockk<PipelineRunQuery>()
    private val emailSender = mockk<EmailSender>(relaxed = true)
    private val scheduler = IncidentScheduler(notifyService, writeService, runQuery, emailSender)

    private fun givenOlder(older: Boolean?) {
        every {
            runQuery.isLastStartOlderThan(PipelineRun.WANTED_CRAWL, IncidentScheduler.MAX_SILENT_HOURS)
        } returns older
    }

    @Test
    @DisplayName("알릴 장애가 없어질 때까지 관리자마다 메일을 보낸다")
    fun sendsEmailToEveryAdmin() {
        val incident = mockk<SystemIncident>(relaxed = true) {
            every { message } returns "<b>회사</b> 저장 실패"
        }
        every { notifyService.notifyNext() } returnsMany listOf(
            IncidentNotifyService.Notified(incident, listOf("a@example.com", "b@example.com")), null
        )
        val body = slot<String>()

        scheduler.notifyAdmins()

        verify { emailSender.send("a@example.com", any(), capture(body)) }
        verify { emailSender.send("b@example.com", any(), any()) }
        assertThat(body.captured).contains("&lt;b&gt;회사").doesNotContain("<b>")
    }

    @Test
    @DisplayName("수집이 14시간 넘게 시작되지 않으면 장애로 올린다")
    fun raisesWhenSilent() {
        givenOlder(true)

        scheduler.checkCrawlStarted()

        verify { writeService.raise(IncidentKind.CRAWL_NOT_STARTED, any(), any()) }
    }

    @Test
    @DisplayName("수집이 다시 시작되면 자동으로 해결한다")
    fun resolvesWhenStarted() {
        givenOlder(false)

        scheduler.checkCrawlStarted()

        verify { writeService.resolveAutomatically(IncidentKind.CRAWL_NOT_STARTED) }
    }

    @Test
    @DisplayName("실행 기록이 한 번도 없으면 판단하지 않는다")
    fun skipsWithoutAnyRun() {
        givenOlder(null)

        scheduler.checkCrawlStarted()

        verify(exactly = 0) { writeService.raise(any(), any(), any()) }
        verify(exactly = 0) { writeService.resolveAutomatically(any()) }
    }
}
