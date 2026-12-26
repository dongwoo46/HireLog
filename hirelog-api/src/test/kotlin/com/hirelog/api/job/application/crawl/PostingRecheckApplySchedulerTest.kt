package com.hirelog.api.job.application.crawl

import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.dao.OptimisticLockingFailureException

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
        verify { service.closeAndPostpone(1L) }
        verify {
            incidents.raise(
                IncidentKind.POSTING_UPDATE_FAILED,
                any(),
                mapOf("snapshotId" to 1L, "error" to "IllegalStateException"),
            )
        }
    }

    @Test
    @DisplayName("뒤로 미루기까지 실패해도 나머지를 반영한다")
    fun continuesWhenPostponeFails() {
        every { service.findPendingIds(any()) } returns listOf(1L, 2L)
        every { service.apply(1L) } throws IllegalStateException("broken")
        every { service.closeAndPostpone(1L) } throws OptimisticLockingFailureException("conflict")

        scheduler.applyPending()

        verify { service.apply(2L) }
    }

    @Test
    @DisplayName("관리자 수정과 겹친 충돌은 장애가 아니라 다음 주기에 다시 반영한다")
    fun retriesConflictWithoutIncident() {
        every { service.findPendingIds(any()) } returns listOf(1L)
        every { service.apply(1L) } throws OptimisticLockingFailureException("conflict")

        scheduler.applyPending()

        verify(exactly = 0) { incidents.raise(any(), any(), any()) }
        verify(exactly = 0) { service.closeAndPostpone(any()) }
    }
}
