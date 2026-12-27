package com.hirelog.api.recommend.application.compute

import com.hirelog.api.common.application.sse.SseEmitterManager
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.recommend.application.compute.port.RecommendRequestStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("지금 계산 알림 테스트")
class RecommendRequestSchedulerTest {
    private val writeService = mockk<RecommendRequestWriteService>()
    private val store = mockk<RecommendRequestStore>()
    private val incidents = mockk<IncidentWriteService>(relaxed = true)
    private val sse = mockk<SseEmitterManager>(relaxed = true)
    private val scheduler = RecommendRequestScheduler(writeService, store, incidents, sse)
    private val kind = IncidentKind.RECOMMEND_REQUEST_DELAYED

    @Test
    @DisplayName("끝난 요청의 회원에게만 화면 알림을 보낸다")
    fun sendsToOwner() {
        every { writeService.notifyNext() } returnsMany listOf(7L, 8L, null)

        scheduler.notifyFinished()

        verify(exactly = 1) { sse.send(7, "RECOMMEND_COMPUTED", any()) }
        verify(exactly = 1) { sse.send(8, "RECOMMEND_COMPUTED", any()) }
    }

    @Test
    @DisplayName("밀린 요청이 있으면 장애로 올리고 없어지면 닫는다")
    fun reportsDelayed() {
        every { store.hasDelayed() } returns true
        scheduler.checkDelayed()
        verify { incidents.raise(kind, any(), any()) }

        every { store.hasDelayed() } returns false
        scheduler.checkDelayed()
        verify { incidents.resolveAutomatically(kind) }
    }
}
