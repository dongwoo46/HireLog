package com.hirelog.api.job.infra.persistence

import com.hirelog.api.common.config.JacksonConfig
import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.job.domain.type.PostingStatus
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.data.redis.RedisConnectionFailureException
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.ValueOperations
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class CachedJobSearchTest {
    private val stored = mutableMapOf<String, String>()
    private val values = mockk<ValueOperations<String, String>>()
    private val redis = mockk<StringRedisTemplate> { every { opsForValue() } returns values }
    private val delegate = mockk<JobSearchPort>()
    private val search = CachedJobSearch(delegate, redis, JacksonConfig().objectMapper(), SimpleMeterRegistry())
    private val item =
        JobSummarySearchItem(
            id = 1,
            brandName = "brand",
            brandPositionName = null,
            positionCategoryName = "category",
            careerType = "EXPERIENCED",
            companyDomain = null,
            companySize = null,
            summaryText = "summary",
            techStackParsed = listOf("Kotlin"),
            createdAt = LocalDateTime.of(2026, 12, 31, 9, 0),
            postingStatus = PostingStatus.CLOSED,
            closedDate = LocalDate.of(2026, 12, 30),
            minYears = 3,
            isRemote = true,
        )
    private val found = JobSummarySearchResult(items = listOf(item), size = 20, hasNext = true, nextCursor = "next")

    @BeforeEach
    fun storeInMap() {
        every { values.get(any<String>()) } answers { stored[firstArg<String>()] }
        every { values.set(any<String>(), any<String>(), any<Duration>()) } answers {
            stored[firstArg<String>()] = secondArg<String>()
        }
    }

    @Test
    fun `같은 조건은 색인을 한 번만 읽고 응답에서 빠지는 마감 상태까지 그대로 돌려준다`() {
        every { delegate.search(any()) } returns found

        repeat(2) { assertThat(search.search(JobSummarySearchQuery(keyword = "kotlin"))).isEqualTo(found) }

        verify(exactly = 1) { delegate.search(any()) }
        verify { values.set(any(), any(), Duration.ofSeconds(60)) }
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

        repeat(2) { search.search(JobSummarySearchQuery(postingIds = PostingIdFilter(exclude = setOf(1L)))) }

        verify(exactly = 2) { delegate.search(any()) }
        assertThat(stored).isEmpty()
    }

    @Test
    fun `빈 결과와 실패는 캐시하지 않는다`() {
        every { delegate.search(any()) } throws IllegalStateException() andThen found.copy(items = emptyList())

        assertThrows<IllegalStateException> { search.search(JobSummarySearchQuery()) }
        search.search(JobSummarySearchQuery())

        assertThat(stored).isEmpty()
    }

    @Test
    fun `Redis 가 죽었거나 저장된 값이 깨져도 색인에서 읽는다`() {
        every { delegate.search(any()) } returns found
        every { values.get(any<String>()) } throws RedisConnectionFailureException("down") andThen "broken"
        every { values.set(any<String>(), any<String>(), any<Duration>()) } throws RedisConnectionFailureException("down")

        repeat(2) { assertThat(search.search(JobSummarySearchQuery())).isEqualTo(found) }
    }
}
