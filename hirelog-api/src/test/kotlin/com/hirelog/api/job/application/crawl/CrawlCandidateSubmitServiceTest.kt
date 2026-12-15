package com.hirelog.api.job.application.crawl

import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import com.hirelog.api.job.application.intake.JdIntakeService
import com.hirelog.api.job.application.intake.UrlIntakeResult
import com.hirelog.api.job.application.summary.view.JobSummaryView
import com.hirelog.api.job.domain.model.CrawlCandidate
import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("CrawlCandidateSubmitService 테스트")
class CrawlCandidateSubmitServiceTest {

    private lateinit var command: CrawlCandidateCommand
    private lateinit var intake: JdIntakeService
    private lateinit var service: CrawlCandidateSubmitService

    private val url = "https://www.wanted.co.kr/wd/1"

    @BeforeEach
    fun setUp() {
        command = mockk(relaxed = true)
        intake = mockk()
        service = CrawlCandidateSubmitService(command, intake)
    }

    private fun pending() = CrawlCandidate.create(url, "WANTED", "회사", "백엔드")

    @Test
    @DisplayName("신규 URL 은 회원 없이 투입하고 SUBMITTED 로 바꾼다")
    fun submitNew() {
        val c = pending()
        every { command.findPendingForSubmit(1L) } returns c
        every { intake.requestUrlWithoutMember("회사", "백엔드", url) } returns
            UrlIntakeResult.NewRequest("req-1")

        val handled = service.submit(1L)

        assertThat(handled).isTrue()
        assertThat(c.status).isEqualTo(CrawlCandidateStatus.SUBMITTED)
        verify { command.save(c) }
    }

    @Test
    @DisplayName("이미 요약된 URL 은 DUPLICATE 로 바꾼다")
    fun submitDuplicate() {
        val c = pending()
        every { command.findPendingForSubmit(1L) } returns c
        every { intake.requestUrlWithoutMember("회사", "백엔드", url) } returns
            UrlIntakeResult.Duplicate(mockk<JobSummaryView>(relaxed = true))

        service.submit(1L)

        assertThat(c.status).isEqualTo(CrawlCandidateStatus.DUPLICATE)
    }

    @Test
    @DisplayName("다른 인스턴스가 잠갔거나 PENDING 이 아니면 투입하지 않는다")
    fun skipWhenNotLocked() {
        every { command.findPendingForSubmit(1L) } returns null

        val handled = service.submit(1L)

        assertThat(handled).isFalse()
        verify(exactly = 0) { intake.requestUrlWithoutMember(any(), any(), any()) }
    }

    @Test
    @DisplayName("실패 기록은 잠금 조회로 얻은 PENDING 행의 시도 횟수를 올린다")
    fun recordFailure() {
        val c = pending()
        every { command.findPendingForSubmit(1L) } returns c

        service.recordFailure(1L, "boom")

        assertThat(c.attemptCount).isEqualTo(1)
        assertThat(c.lastError).isEqualTo("boom")
        verify { command.save(c) }
    }

    @Test
    @DisplayName("다른 인스턴스가 이미 SUBMITTED 로 바꿨거나 잠갔으면 실패를 기록하지 않는다")
    fun recordFailureSkipsWhenNotPending() {
        every { command.findPendingForSubmit(1L) } returns null

        service.recordFailure(1L, "boom")

        verify(exactly = 0) { command.save(any()) }
        verify(exactly = 0) { command.findById(any()) }
    }
}
