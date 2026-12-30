package com.hirelog.api.company.infra.scheduler

import com.hirelog.api.company.application.CompanyIndexService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class CompanyIndexSchedulerTest {
    private val service = mockk<CompanyIndexService>(relaxed = true)

    @Test
    @DisplayName("서버가 뜨면서 색인을 만들고, 실패해도 서버 시작은 막지 않는다")
    fun syncsOnStart() {
        every { service.syncAll() } throws IllegalStateException("opensearch down")
        val scheduler = CompanyIndexScheduler(service)

        assertThatCode { scheduler.start() }.doesNotThrowAnyException()
        scheduler.stop()

        verify(exactly = 1) { service.syncAll() }
    }

    @Test
    @DisplayName("첫 색인은 시작하는 스레드에서, 다음부터는 전용 스레드에서 돌아 공용 스케줄러를 잡지 않는다")
    fun runsOnOwnThread() {
        val runners = LinkedBlockingQueue<String>()
        every { service.syncAll() } answers { runners.add(Thread.currentThread().name) }
        val scheduler = CompanyIndexScheduler(service, Duration.ofMillis(10))

        scheduler.start()
        try {
            assertThat(runners.poll(5, TimeUnit.SECONDS)).isEqualTo(Thread.currentThread().name)
            assertThat(runners.poll(5, TimeUnit.SECONDS)).isEqualTo("company-index")
        } finally {
            scheduler.stop()
        }
        assertThat(scheduler.isRunning).isFalse()
    }
}
