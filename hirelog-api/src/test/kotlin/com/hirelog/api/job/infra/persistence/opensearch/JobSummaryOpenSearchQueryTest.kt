package com.hirelog.api.job.infra.persistence.opensearch

import com.hirelog.api.job.application.summary.query.JobRegion
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.job.domain.type.PostingStatus
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.opensearch.client.json.jackson.JacksonJsonpMapper
import java.io.StringWriter
import java.time.LocalDate

class JobSummaryOpenSearchQueryTest {
    private val searchQuery = JobSummaryOpenSearchQuery(mockk(relaxed = true), mockk(relaxed = true))

    // Query.toString() 은 JSON 이 아니므로 매퍼로 직렬화해서 본다
    private fun render(query: JobSummarySearchQuery): String {
        val mapper = JacksonJsonpMapper()
        val writer = StringWriter()
        mapper.jsonProvider().createGenerator(writer).use { generator ->
            searchQuery.buildQuery(query).serialize(generator, mapper)
        }
        return writer.toString()
    }

    @Test
    fun `날짜 조건이 없으면 기존처럼 전체 조회다`() {
        val rendered = render(JobSummarySearchQuery())

        assertTrue(rendered.contains("match_all"))
        assertFalse(rendered.contains("range"))
    }

    @Test
    fun `시작일만 있으면 그날 0시 이상으로 거른다`() {
        val rendered = render(JobSummarySearchQuery(createdFrom = LocalDate.of(2026, 12, 1)))

        assertTrue(rendered.contains("\"range\""))
        assertTrue(rendered.contains("\"createdAt\""))
        assertTrue(rendered.contains("\"gte\":\"2026-12-01T00:00:00\""))
        assertFalse(rendered.contains("\"lt\""))
        assertFalse(rendered.contains("match_all"))
    }

    @Test
    fun `종료일은 그날을 포함하도록 다음날 0시 미만으로 거른다`() {
        val rendered = render(JobSummarySearchQuery(createdTo = LocalDate.of(2026, 12, 15)))

        assertTrue(rendered.contains("\"lt\":\"2026-12-16T00:00:00\""))
        assertFalse(rendered.contains("\"gte\""))
    }

    @Test
    fun `시작일과 종료일이 함께 있으면 한 범위로 거른다`() {
        val rendered =
            render(
                JobSummarySearchQuery(
                    createdFrom = LocalDate.of(2026, 12, 1),
                    createdTo = LocalDate.of(2026, 12, 15),
                ),
            )

        assertTrue(rendered.contains("\"gte\":\"2026-12-01T00:00:00\""))
        assertTrue(rendered.contains("\"lt\":\"2026-12-16T00:00:00\""))
    }

    @Test
    fun `키워드와 함께 써도 날짜 필터가 유지된다`() {
        val rendered =
            render(
                JobSummarySearchQuery(
                    keyword = "백엔드",
                    createdFrom = LocalDate.of(2026, 12, 1),
                ),
            )

        assertTrue(rendered.contains("\"range\""))
        assertTrue(rendered.contains("백엔드"))
    }

    @Test
    fun `모집 중은 마감으로 확인됐거나 마감일이 지난 공고를 뺀다`() {
        val rendered = render(JobSummarySearchQuery(postingStatus = PostingStatus.OPEN))

        assertTrue(rendered.contains("\"must_not\""))
        assertTrue(rendered.contains("\"postingStatus\":{\"query\":\"CLOSED\"}"))
        assertTrue(rendered.contains("\"closedDate\":{\"lt\":\"${LocalDate.now()}\"}"))
    }

    @Test
    fun `연차는 맞지 않는 공고만 빼서 모르는 공고를 남긴다`() {
        val rendered = render(JobSummarySearchQuery(years = 3..3))

        assertTrue(rendered.contains("\"must_not\""))
        assertTrue(rendered.contains("\"minYears\":{\"gt\":3}"))
        assertTrue(rendered.contains("\"maxYears\":{\"lt\":3}"))
    }

    @Test
    fun `지역과 원격은 하나라도 맞으면 찾는다`() {
        val rendered = render(JobSummarySearchQuery(regions = listOf(JobRegion.SEOUL, JobRegion.REMOTE)))

        assertTrue(rendered.contains("\"prefix\":{\"location\":{\"value\":\"서울\"}}"))
        assertTrue(rendered.contains("\"isRemote\":{\"value\":true}"))
        assertTrue(rendered.contains("\"minimum_should_match\":\"1\""))
        assertFalse(rendered.contains("경기"))
    }

    @Test
    fun `찾은 공고 번호만 남기고 뺄 번호는 뺀다`() {
        val rendered = render(JobSummarySearchQuery(postingIds = PostingIdFilter(include = setOf(1, 2), exclude = setOf(3))))

        assertTrue(rendered.contains("\"terms\":{\"id\":[1,2]}"))
        assertTrue(rendered.substringAfter("must_not").contains("\"terms\":{\"id\":[3]}"))
    }

    @Test
    fun `맞는 공고 번호가 없으면 검색하지 않고 빈 결과를 준다`() {
        val result = searchQuery.search(JobSummarySearchQuery(postingIds = PostingIdFilter(include = emptySet())))

        assertTrue(result.items.isEmpty())
    }

    @Test
    fun `마감은 둘 중 하나에 해당하는 공고만 남긴다`() {
        val rendered = render(JobSummarySearchQuery(postingStatus = PostingStatus.CLOSED))

        assertTrue(rendered.contains("\"should\""))
        assertTrue(rendered.contains("\"minimum_should_match\":\"1\""))
        assertFalse(rendered.contains("must_not"))
    }
}
