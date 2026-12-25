package com.hirelog.api.incident.application

import com.hirelog.api.common.infra.mail.EmailSender
import com.hirelog.api.incident.application.port.PipelineRunQuery
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.SystemIncident
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.web.util.HtmlUtils

/**
 * 장애 알림 발송과 «수집이 시작되지 않음» 감시
 *
 * 수집기가 아예 안 돌거나 DB 에 기록하지 못하면 수집기 스스로는 알릴 수 없음
 */
@Component
class IncidentScheduler(
    private val notifyService: IncidentNotifyService,
    private val writeService: IncidentWriteService,
    private val runQuery: PipelineRunQuery,
    private val emailSender: EmailSender
) {

    companion object {
        /** 수집 간격 12시간 + 여유 2시간 */
        const val MAX_SILENT_HOURS = 14
        private const val MAX_NOTIFY_PER_RUN = 20
    }

    @Scheduled(cron = "30 * * * * *")
    fun notifyAdmins() {
        repeat(MAX_NOTIFY_PER_RUN) {
            val (incident, emails) = notifyService.notifyNext() ?: return
            emails.forEach { emailSender.send(it, "[HireLog] 장애 알림: ${incident.type}", emailBody(incident)) }
        }
    }

    // 메일은 HTML 로 나감. 메시지에 수집한 회사명과 제목이 들어 있음
    private fun emailBody(incident: SystemIncident): String =
        """
        <p>${HtmlUtils.htmlEscape(incident.message, "UTF-8")}</p>
        <p>발생: ${incident.firstOccurredAt}</p>
        <p>관리자 페이지의 «장애 기록» 에서 확인해 주세요.</p>
        """.trimIndent()

    @Scheduled(cron = "0 15 * * * *")
    fun checkCrawlStarted() {
        val silent = runQuery.isLastStartOlderThan(PipelineRun.WANTED_CRAWL, MAX_SILENT_HOURS) ?: return
        if (!silent) {
            writeService.resolveAutomatically(IncidentKind.CRAWL_NOT_STARTED)
            return
        }
        writeService.raise(
            IncidentKind.CRAWL_NOT_STARTED,
            "원티드 수집이 ${MAX_SILENT_HOURS}시간 넘게 시작되지 않았어요."
        )
    }
}
