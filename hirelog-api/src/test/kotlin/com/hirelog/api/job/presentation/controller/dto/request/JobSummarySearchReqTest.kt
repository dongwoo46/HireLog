package com.hirelog.api.job.presentation.controller.dto.request

import com.hirelog.api.job.application.summary.query.DeadlineFilter
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery.SortBy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

class JobSummarySearchReqTest {
    @Test
    fun `등록일 범위가 검색 조건으로 그대로 전달된다`() {
        val query =
            JobSummarySearchReq(
                createdFrom = LocalDate.of(2026, 12, 1),
                createdTo = LocalDate.of(2026, 12, 15),
            ).toQuery()

        assertEquals(LocalDate.of(2026, 12, 1), query.createdFrom)
        assertEquals(LocalDate.of(2026, 12, 15), query.createdTo)
    }

    @Test
    fun `등록일을 주지 않으면 조건에 날짜가 없다`() {
        val query = JobSummarySearchReq().toQuery()

        assertNull(query.createdFrom)
        assertNull(query.createdTo)
    }

    @Test
    fun `시작일만 있어도 허용한다`() {
        val query = JobSummarySearchReq(createdFrom = LocalDate.of(2026, 12, 1)).toQuery()

        assertEquals(LocalDate.of(2026, 12, 1), query.createdFrom)
        assertNull(query.createdTo)
    }

    @Test
    fun `종료일만 있어도 허용한다`() {
        val query = JobSummarySearchReq(createdTo = LocalDate.of(2026, 12, 15)).toQuery()

        assertNull(query.createdFrom)
        assertEquals(LocalDate.of(2026, 12, 15), query.createdTo)
    }

    @Test
    fun `시작일과 종료일이 같은 날이면 허용한다`() {
        val day = LocalDate.of(2026, 12, 15)

        val query = JobSummarySearchReq(createdFrom = day, createdTo = day).toQuery()

        assertEquals(day, query.createdFrom)
        assertEquals(day, query.createdTo)
    }

    @Test
    fun `연차 6 부터는 그 이상을 모두 찾는다`() {
        assertEquals(0..0, JobSummarySearchReq(years = 0).toQuery().years)
        assertEquals(5..5, JobSummarySearchReq(years = 5).toQuery().years)
        assertEquals(6..Int.MAX_VALUE, JobSummarySearchReq(years = 6).toQuery().years)
        assertNull(JobSummarySearchReq().toQuery().years)
        assertThrows<IllegalArgumentException> { JobSummarySearchReq(years = -1).toQuery() }
    }

    @Test
    fun `연차 구간은 시작과 끝을 모두 포함해 찾는다`() {
        assertEquals(1..3, JobSummarySearchReq(years = 1, yearsTo = 3).toQuery().years)
        assertEquals(2..Int.MAX_VALUE, JobSummarySearchReq(years = 2, yearsTo = 6).toQuery().years)
        assertEquals(0..4, JobSummarySearchReq(yearsTo = 4).toQuery().years)
        assertThrows<IllegalArgumentException> { JobSummarySearchReq(years = 4, yearsTo = 2).toQuery() }
    }

    @Test
    fun `상시채용은 마감 임박순 대신 최신순으로 준다`() {
        val req = JobSummarySearchReq(sortBy = "DEADLINE_ASC")

        assertEquals(SortBy.DEADLINE_ASC, req.toQuery().sortBy)
        assertEquals(SortBy.CREATED_AT_DESC, req.copy(deadline = DeadlineFilter.OPEN_ENDED).toQuery().sortBy)
        assertEquals(SortBy.CREATED_AT_DESC, req.copy(sortBy = "NOPE").toQuery().sortBy)
    }

    @Test
    fun `시작일이 종료일보다 늦으면 거절한다`() {
        val req =
            JobSummarySearchReq(
                createdFrom = LocalDate.of(2026, 12, 16),
                createdTo = LocalDate.of(2026, 12, 15),
            )

        assertThrows<IllegalArgumentException> { req.toQuery() }
    }
}
