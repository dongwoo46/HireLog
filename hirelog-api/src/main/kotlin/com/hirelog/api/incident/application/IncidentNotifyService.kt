package com.hirelog.api.incident.application

import com.hirelog.api.common.logging.log
import com.hirelog.api.incident.application.port.IncidentCommand
import com.hirelog.api.incident.application.port.PipelineRunCommand
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.SystemIncident
import com.hirelog.api.member.application.port.MemberQuery
import com.hirelog.api.member.domain.MemberRole
import com.hirelog.api.notification.application.port.NotificationCommand
import com.hirelog.api.notification.domain.model.Notification
import com.hirelog.api.notification.domain.type.NotificationReferenceType
import com.hirelog.api.notification.domain.type.NotificationType
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 장애 알림 저장
 *
 * 트랜잭션 정책:
 * - 장애 한 건 = 트랜잭션 1개 (행 잠금 + 사이트 알림 + 알림 표시를 함께 커밋해 장애당 한 번만 알림)
 * - 이메일은 되돌릴 수 없어 커밋 뒤에 호출한 쪽이 발송
 * - 수집 성공은 사이트 알림만 (매시간 회차라 메일은 하루 24통)
 */
@Service
class IncidentNotifyService(
    private val incidentCommand: IncidentCommand,
    private val memberQuery: MemberQuery,
    private val notificationCommand: NotificationCommand,
    private val runCommand: PipelineRunCommand
) {

    data class Notified(val incident: SystemIncident, val emails: List<String>)

    /** @return 알릴 장애나 관리자가 없으면 null */
    @Transactional
    fun notifyNext(): Notified? {
        val incident = incidentCommand.lockNextUnnotified() ?: return null
        val admins = memberQuery.findActiveByRole(MemberRole.ADMIN)
        if (admins.isEmpty()) {
            log.error("[SYSTEM_INCIDENT_NO_ADMIN] id={}, type={}", incident.id, incident.type)
            return null
        }

        notificationCommand.saveAll(admins.map { toNotification(it.id, incident) })
        incidentCommand.markNotified(incident.id)
        return Notified(incident, admins.map { it.email })
    }

    /** @return 알릴 성공 회차나 관리자가 없으면 false */
    @Transactional
    fun notifyNextSucceededRun(): Boolean {
        val run = runCommand.lockNextUnnotifiedSuccess(PipelineRun.WANTED_CRAWL) ?: return false
        val admins = memberQuery.findActiveByRole(MemberRole.ADMIN)
        if (admins.isEmpty()) {
            log.error("[CRAWL_SUCCESS_NO_ADMIN] runId={}", run.id)
            return false
        }

        notificationCommand.saveAll(admins.map { toRunNotification(it.id, run) })
        runCommand.markNotified(run.id)
        return true
    }

    private fun toRunNotification(memberId: Long, run: PipelineRun): Notification {
        val details = run.metrics["details"] as? Map<*, *>
        val saved = details?.get("saved") ?: 0
        val failed = (details?.get("failed") as? Number)?.toInt() ?: 0
        val companies = ((run.metrics["companies"] as? Map<*, *>)?.get("saved") as? Number)?.toInt() ?: 0
        val companyNote = if (companies > 0) ", 회사 ${companies}곳" else ""
        val failedNote = if (failed > 0) " (읽기 실패 ${failed}건)" else ""
        return Notification.create(
            memberId = memberId,
            type = NotificationType.CRAWL_SUCCEEDED,
            title = "원티드 수집에 성공했어요",
            message = "새 공고 ${saved}건$companyNote 저장$failedNote",
            referenceType = NotificationReferenceType.PIPELINE_RUN,
            referenceId = run.id
        )
    }

    private fun toNotification(memberId: Long, incident: SystemIncident): Notification =
        Notification.create(
            memberId = memberId,
            type = NotificationType.SYSTEM_INCIDENT,
            title = "장애가 생겼어요",
            message = incident.message,
            referenceType = NotificationReferenceType.SYSTEM_INCIDENT,
            referenceId = incident.id
        )
}
