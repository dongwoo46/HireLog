package com.hirelog.api.job.application.intake

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.application.outbox.OutboxEventWriteService
import com.hirelog.api.common.infra.storage.FileStorageService
import com.hirelog.api.job.application.jobsummaryprocessing.JdSummaryProcessingWriteService
import com.hirelog.api.job.application.summary.JobSummaryRequestWriteService
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.view.JobSummaryView
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("JdIntakeService.requestUrlWithoutMember 테스트")
class JdIntakeServiceWithoutMemberTest {

    private lateinit var requestWriteService: JobSummaryRequestWriteService
    private lateinit var processingWriteService: JdSummaryProcessingWriteService
    private lateinit var outboxEventWriteService: OutboxEventWriteService
    private lateinit var jobSummaryQuery: JobSummaryQuery
    private lateinit var service: JdIntakeService

    private val url = "https://www.wanted.co.kr/wd/1"

    @BeforeEach
    fun setUp() {
        requestWriteService = mockk(relaxed = true)
        processingWriteService = mockk(relaxed = true)
        outboxEventWriteService = mockk(relaxed = true)
        jobSummaryQuery = mockk()
        service = JdIntakeService(
            mockk<FileStorageService>(),
            requestWriteService,
            processingWriteService,
            outboxEventWriteService,
            jobSummaryQuery,
            ObjectMapper()
        )
    }

    @Test
    @DisplayName("신규 URL 은 요청 기록 없이 처리 시작과 Outbox 만 만든다")
    fun newUrlSkipsRequestRecord() {
        every { jobSummaryQuery.findBySourceUrl(url) } returns null

        val result = service.requestUrlWithoutMember("회사", "백엔드", url)

        assertThat(result).isInstanceOf(UrlIntakeResult.NewRequest::class.java)
        val requestId = (result as UrlIntakeResult.NewRequest).requestId
        verify(exactly = 0) { requestWriteService.createRequest(any(), any()) }
        verify(exactly = 1) { processingWriteService.startProcessing(requestId, "회사", "백엔드") }
        verify(exactly = 1) { outboxEventWriteService.append(any()) }
    }

    @Test
    @DisplayName("이미 요약된 URL 은 Duplicate 이고 아무것도 저장하지 않는다")
    fun duplicateUrlStoresNothing() {
        every { jobSummaryQuery.findBySourceUrl(url) } returns mockk<JobSummaryView>(relaxed = true)

        val result = service.requestUrlWithoutMember("회사", "백엔드", url)

        assertThat(result).isInstanceOf(UrlIntakeResult.Duplicate::class.java)
        verify(exactly = 0) { requestWriteService.createRequest(any(), any()) }
        verify(exactly = 0) { processingWriteService.startProcessing(any(), any(), any()) }
        verify(exactly = 0) { outboxEventWriteService.append(any()) }
    }

    @Test
    @DisplayName("URL 형식이 잘못되면 예외를 던진다")
    fun invalidUrlThrows() {
        assertThatThrownBy {
            service.requestUrlWithoutMember("회사", "백엔드", "not a url")
        }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
