package com.hirelog.api.job.presentation.controller.dto.request

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

class JobSummarySearchReqTest {

    @Test
    fun `등록일 범위가 검색 조건으로 그대로 전달된다`() {
        val query = JobSummarySearchReq(
            createdFrom = LocalDate.of(2026, 12, 1),
            createdTo = LocalDate.of(2026, 12, 15)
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
    fun `시작일이 종료일보다 늦으면 거절한다`() {
        val req = JobSummarySearchReq(
            createdFrom = LocalDate.of(2026, 12, 16),
            createdTo = LocalDate.of(2026, 12, 15)
        )

        assertThrows<IllegalArgumentException> { req.toQuery() }
    }
}
