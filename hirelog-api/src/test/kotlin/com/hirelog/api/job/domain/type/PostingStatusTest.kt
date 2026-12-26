package com.hirelog.api.job.domain.type

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class PostingStatusTest {
    private val today = LocalDate.of(2026, 12, 27)

    @Test
    fun `마감일 당일까지는 모집 중이다`() {
        assertFalse(PostingStatus.OPEN.isClosedOn(today, closedDate = today))
        assertTrue(PostingStatus.OPEN.isClosedOn(today, closedDate = today.minusDays(1)))
    }

    @Test
    fun `마감일이 없으면 마감을 확인한 공고만 마감이다`() {
        assertFalse(PostingStatus.OPEN.isClosedOn(today, closedDate = null))
        assertTrue(PostingStatus.CLOSED.isClosedOn(today, closedDate = null))
    }

    @Test
    fun `마감일이 남아도 마감을 확인했으면 마감이다`() {
        assertTrue(PostingStatus.CLOSED.isClosedOn(today, closedDate = today.plusDays(7)))
    }
}
