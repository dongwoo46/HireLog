package com.hirelog.api.job.infra.persistence

import com.github.benmanes.caffeine.cache.Ticker
import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration

class CachedJobSearchTest {
    private val delegate = mockk<JobSearchPort>()
    private var nanos = 0L
    private val search = CachedJobSearch(delegate, SimpleMeterRegistry(), Ticker { nanos })
    private val found = JobSummarySearchResult(items = listOf(mockk()), size = 20, hasNext = false, nextCursor = null)

    @Test
    fun `같은 조건은 만료 전까지 색인을 한 번만 읽는다`() {
        every { delegate.search(any()) } returns found

        repeat(2) { assertThat(search.search(JobSummarySearchQuery(keyword = "kotlin"))).isSameAs(found) }
        verify(exactly = 1) { delegate.search(any()) }

        nanos += Duration.ofSeconds(61).toNanos()
        search.search(JobSummarySearchQuery(keyword = "kotlin"))
        verify(exactly = 2) { delegate.search(any()) }
    }

    @Test
    fun `조건이나 커서가 다르면 따로 읽는다`() {
        every { delegate.search(any()) } returns found

        search.search(JobSummarySearchQuery())
        search.search(JobSummarySearchQuery(cursor = "next"))

        verify(exactly = 2) { delegate.search(any()) }
    }

    @Test
    fun `회원 조건을 번호로 푼 검색은 캐시하지 않는다`() {
        every { delegate.search(any()) } returns found
        val queries =
            listOf(
                JobSummarySearchQuery(postingIds = PostingIdFilter(include = setOf(1L))),
                JobSummarySearchQuery(postingIds = PostingIdFilter(exclude = setOf(1L))),
            )

        (queries + queries).forEach { search.search(it) }

        verify(exactly = 4) { delegate.search(any()) }
    }

    @Test
    fun `빈 결과와 실패는 캐시하지 않는다`() {
        val empty = found.copy(items = emptyList())
        every { delegate.search(any()) } throws IllegalStateException() andThen empty andThen found

        assertThrows<IllegalStateException> { search.search(JobSummarySearchQuery()) }
        assertThat(search.search(JobSummarySearchQuery())).isSameAs(empty)
        assertThat(search.search(JobSummarySearchQuery())).isSameAs(found)
    }
}
