package com.hirelog.api.job.application.summary

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.application.outbox.OutboxEventWriteService
import com.hirelog.api.common.domain.outbox.AggregateType
import com.hirelog.api.common.domain.outbox.OutboxEvent
import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.summary.JobSummaryOutboxConstants.EventType
import com.hirelog.api.job.application.summary.payload.JobSummaryOutboxPayload
import com.hirelog.api.job.domain.model.JobSummary
import org.springframework.stereotype.Component

/** 공고 변경을 검색 색인에 알리는 outbox 발행. 부르는 쪽의 트랜잭션에 함께 저장됨 */
@Component
class JobSummaryOutboxPublisher(
    private val objectMapper: ObjectMapper,
    private val outboxEventWriteService: OutboxEventWriteService,
) {
    /** 색인 문서 전체를 지금 값으로 덮어씀 */
    fun publishIndexed(summary: JobSummary) =
        append(summary, EventType.CREATED, objectMapper.writeValueAsString(JobSummaryOutboxPayload.from(summary)))

    fun publishDeleted(summary: JobSummary) = append(summary, EventType.DELETED, """{"id":${summary.id}}""")

    private fun append(
        summary: JobSummary,
        eventType: String,
        payload: String,
    ) {
        outboxEventWriteService.append(
            OutboxEvent.occurred(
                aggregateType = AggregateType.JOB_SUMMARY,
                aggregateId = summary.id.toString(),
                eventType = eventType,
                payload = payload,
            ),
        )
        log.info("[JOB_SUMMARY_OUTBOX_APPENDED] summaryId={}, eventType={}", summary.id, eventType)
    }
}
