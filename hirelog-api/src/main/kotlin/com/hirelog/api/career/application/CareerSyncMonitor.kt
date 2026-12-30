package com.hirelog.api.career.application

import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** 동기화가 멈춘 것은 맥북이 알릴 수 없어 서버가 매시 확인 */
@Component
class CareerSyncMonitor(
    private val service: CareerSyncService,
    private val incidents: IncidentWriteService,
) {
    @Scheduled(cron = "0 20 * * * *")
    fun checkStalled() {
        if (!service.isStalled()) {
            incidents.resolveAutomatically(IncidentKind.CAREER_SYNC_STALLED)
            return
        }
        incidents.raise(
            IncidentKind.CAREER_SYNC_STALLED,
            "커리어 기록 동기화가 ${CareerSyncService.MAX_SILENT_DAYS}일 넘게 끝나지 않았어요.",
        )
    }
}
