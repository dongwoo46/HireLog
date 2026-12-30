package com.hirelog.api.career

import com.hirelog.api.career.application.CareerSyncMonitor
import com.hirelog.api.career.application.CareerSyncService
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("커리어 동기화 감시 테스트")
class CareerSyncMonitorTest {
    private val service = mockk<CareerSyncService>()
    private val incidents = mockk<IncidentWriteService>(relaxed = true)
    private val monitor = CareerSyncMonitor(service, incidents)

    @Test
    @DisplayName("동기화가 멈추면 장애로 올리고 다시 되면 닫는다")
    fun raisesAndResolves() {
        every { service.isStalled() } returnsMany listOf(true, false)

        monitor.checkStalled()
        monitor.checkStalled()

        verify(exactly = 1) { incidents.raise(IncidentKind.CAREER_SYNC_STALLED, any(), any()) }
        verify(exactly = 1) { incidents.resolveAutomatically(IncidentKind.CAREER_SYNC_STALLED) }
    }
}
