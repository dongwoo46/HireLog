package com.hirelog.api.job.application.summary

import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.relation.application.memberjobsummary.port.RatingQueueQuery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("이어서 평가하기 조회 테스트")
class RatingQueueReadServiceTest {
    private val queueQuery = mockk<RatingQueueQuery>()
    private val searchQuery = mockk<JobSearchPort>()
    private val cardReader = mockk<JobCardReader>()
    private val service = RatingQueueReadService(queueQuery, searchQuery, cardReader)

    private fun item(id: Long) = JobSummarySearchItem(id, "회사", null, "", "BOTH", null, null, "", null, LocalDateTime.now())

    @Test
    @DisplayName("남은 수만큼 뽑고, 검색 결과의 순서와 상관없이 뽑은 순서로 준다")
    fun keepsQueueOrder() {
        every { queueQuery.countFirstRound(7) } returns 37
        every { queueQuery.findUnrated(7, 3) } returns listOf(5, 9, 2)
        every { searchQuery.search(any()) } returns JobSummarySearchResult(listOf(item(9), item(2), item(5)), 3, false, null)
        every { cardReader.attach(any(), 7, null) } answers { firstArg() }

        val queue = service.get(7)

        assertThat(queue.rated).isEqualTo(37)
        assertThat(queue.items.map { it.id }).containsExactly(5, 9, 2)
    }

    @Test
    @DisplayName("다 매겼으면 더 뽑지 않는다")
    fun stopsAtTarget() {
        every { queueQuery.countFirstRound(7) } returns 41

        assertThat(service.get(7).items).isEmpty()
        verify(exactly = 0) { queueQuery.findUnrated(any(), any()) }
    }
}
