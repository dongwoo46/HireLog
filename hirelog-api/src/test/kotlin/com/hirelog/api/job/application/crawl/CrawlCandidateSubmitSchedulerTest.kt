package com.hirelog.api.job.application.crawl

import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("CrawlCandidateSubmitScheduler 테스트")
class CrawlCandidateSubmitSchedulerTest {

    private lateinit var command: CrawlCandidateCommand
    private lateinit var submitService: CrawlCandidateSubmitService
    private lateinit var scheduler: CrawlCandidateSubmitScheduler

    @BeforeEach
    fun setUp() {
        command = mockk()
        submitService = mockk(relaxed = true)
        scheduler = CrawlCandidateSubmitScheduler(command, submitService)
    }

    @Test
    @DisplayName("대기 후보가 없으면 아무것도 투입하지 않는다")
    fun emptyBatch() {
        every { command.findPendingIds(any()) } returns emptyList()

        scheduler.submitPending()

        verify(exactly = 0) { submitService.submit(any()) }
    }

    @Test
    @DisplayName("한 건이 실패해도 예외 종류만 기록하고 나머지를 계속 처리한다")
    fun continuesAfterFailure() {
        every { command.findPendingIds(any()) } returns listOf(1L, 2L, 3L)
        every { submitService.submit(1L) } returns true
        every { submitService.submit(2L) } throws IllegalStateException("boom")
        every { submitService.submit(3L) } returns true

        scheduler.submitPending()

        verify { submitService.recordFailure(2L, "IllegalStateException") }
        verify { submitService.submit(3L) }
    }

    @Test
    @DisplayName("실패 기록 자체가 던져도 남은 후보 처리를 멈추지 않는다")
    fun continuesWhenRecordFailureThrows() {
        every { command.findPendingIds(any()) } returns listOf(1L, 2L)
        every { submitService.submit(1L) } throws IllegalStateException("boom")
        every { submitService.recordFailure(1L, any()) } throws IllegalArgumentException("not pending")
        every { submitService.submit(2L) } returns true

        scheduler.submitPending()

        verify { submitService.submit(2L) }
    }
}
