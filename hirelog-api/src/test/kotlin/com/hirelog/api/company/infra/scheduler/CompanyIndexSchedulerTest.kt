package com.hirelog.api.company.infra.scheduler

import com.hirelog.api.company.application.CompanyIndexService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class CompanyIndexSchedulerTest {
    private val service = mockk<CompanyIndexService>(relaxed = true)

    @Test
    @DisplayName("서버가 뜨면서 색인을 만들고, 실패해도 서버 시작은 막지 않는다")
    fun syncsOnStart() {
        every { service.syncAll() } throws IllegalStateException("opensearch down")

        assertThatCode { CompanyIndexScheduler(service).start() }.doesNotThrowAnyException()

        verify(exactly = 1) { service.syncAll() }
    }
}
