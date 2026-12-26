package com.hirelog.api.job.application.crawl

import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("재확인한 공고 반영 스케줄러 테스트")
class PostingRecheckApplySchedulerTest {
    private val service = mockk<PostingRecheckApplyService>(relaxed = true)
    private val incidents = mockk<IncidentWriteService>(relaxed = true)
    private val scheduler = PostingRecheckApplyScheduler(service, incidents)

    @Test
    @DisplayName("한 건이 실패해도 나머지를 반영하고 실패는 장애로 남긴다")
    fun continuesAfterFailure() {
        every { service.findPendingIds(any()) } returns listOf(1L, 2L)
        every { service.apply(1L) } throws IllegalStateException("broken")

        scheduler.applyPending()

        verify { service.apply(2L) }
        verify {
            incidents.raise(
                IncidentKind.POSTING_UPDATE_FAILED,
                any(),
                mapOf("snapshotId" to 1L, "error" to "IllegalStateException"),
            )
        }
    }
}
