package com.hirelog.api.job.application.summary

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.hirelog.api.job.application.summary.payload.JobSummaryOutboxPayload
import com.hirelog.api.job.application.summary.payload.JobSummarySearchPayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class JobSummaryOutboxPayloadTest {
    private val mapper = jacksonObjectMapper()

    private val withoutPostingStatus =
        """
        {"id":1,"jobSnapshotId":1,"brandId":1,"brandName":"예시회사","positionId":1,"positionName":"Backend Engineer",
         "positionCategoryId":1,"positionCategoryName":"IT","careerType":"NEW","summaryText":"s",
         "responsibilities":"r","requiredQualifications":"q","createdAt":"2026-12-01T00:00:00"}
        """.trimIndent()

    @Test
    fun `배포 전에 쌓인 메시지도 읽고 마감 여부는 비워 둔다`() {
        val payload = JobSummarySearchPayload.from(mapper.readValue<JobSummaryOutboxPayload>(withoutPostingStatus))

        assertNull(payload.postingStatus)
        assertNull(payload.closedDate)
    }

    @Test
    fun `마감 상태와 마감일을 색인 문서로 옮긴다`() {
        val message = withoutPostingStatus.dropLast(1) + ""","postingStatus":"CLOSED","closedDate":"2026-12-20"}"""

        val payload = JobSummarySearchPayload.from(mapper.readValue<JobSummaryOutboxPayload>(message))

        assertEquals("CLOSED", payload.postingStatus)
        assertEquals("2026-12-20", payload.closedDate)
    }
}
