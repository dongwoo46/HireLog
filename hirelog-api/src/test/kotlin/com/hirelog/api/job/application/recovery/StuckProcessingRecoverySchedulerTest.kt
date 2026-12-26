package com.hirelog.api.job.application.recovery

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.common.application.sse.SseEmitterManager
import com.hirelog.api.common.domain.LlmProvider
import com.hirelog.api.job.application.jdsummaryprocessing.port.JdSummaryProcessingCommand
import com.hirelog.api.job.application.jdsummaryprocessing.port.JdSummaryProcessingQuery
import com.hirelog.api.job.application.summary.JobSummaryRequestWriteService
import com.hirelog.api.job.application.summary.JobSummaryWriteService
import com.hirelog.api.job.application.summary.SnapshotAlreadySummarizedException
import com.hirelog.api.job.application.summary.pipeline.PostLlmProcessor
import com.hirelog.api.job.application.summary.view.JobSummaryInsightResult
import com.hirelog.api.job.application.summary.view.JobSummaryLlmResult
import com.hirelog.api.job.domain.model.JdSummaryProcessing
import com.hirelog.api.job.domain.type.CareerType
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.job.domain.type.CompanySize
import com.hirelog.api.job.domain.type.JdSummaryProcessingStatus
import com.hirelog.api.notification.application.NotificationWriteService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.util.UUID

@DisplayName("StuckProcessingRecoveryScheduler 테스트")
class StuckProcessingRecoverySchedulerTest {
    private lateinit var scheduler: StuckProcessingRecoveryScheduler
    private lateinit var processingQuery: JdSummaryProcessingQuery
    private lateinit var processingCommand: JdSummaryProcessingCommand
    private lateinit var summaryWriteService: JobSummaryWriteService
    private lateinit var postProcessor: PostLlmProcessor
    private lateinit var objectMapper: ObjectMapper
    private lateinit var jobSummaryRequestWriteService: JobSummaryRequestWriteService
    private lateinit var notificationWriteService: NotificationWriteService
    private lateinit var sseEmitterManager: SseEmitterManager

    @BeforeEach
    fun setUp() {
        processingQuery = mockk()
        processingCommand = mockk(relaxed = true)
        summaryWriteService = mockk(relaxed = true)
        postProcessor = mockk()
        objectMapper = jacksonObjectMapper()
        jobSummaryRequestWriteService = mockk(relaxed = true)
        notificationWriteService = mockk(relaxed = true)
        sseEmitterManager = mockk(relaxed = true)

        scheduler =
            StuckProcessingRecoveryScheduler(
                processingQuery,
                processingCommand,
                summaryWriteService,
                postProcessor,
                objectMapper,
                RecoveryFailureNotifier(jobSummaryRequestWriteService, notificationWriteService, sseEmitterManager),
            )
    }

    @Nested
    @DisplayName("recoverStuckProcessing은")
    inner class RecoverStuckProcessingTest {
        @Test
        @DisplayName("Stuck Processing이 없으면 아무것도 하지 않는다")
        fun shouldDoNothingWhenNoStuck() {
            every {
                processingQuery.findStuckWithLlmResult(any(), any(), any())
            } returns emptyList()

            scheduler.recoverStuckProcessing()

            verify(exactly = 0) { processingCommand.update(any()) }
        }

        @Test
        @DisplayName("저장해 둔 결과로 등록한 제목의 공고를 다시 저장한다")
        fun shouldStoreFromSavedResult() {
            val resolved = PostLlmProcessor.ResolvedEntities(mockk(), mockk(), mockk { every { id } returns 7L })
            every { postProcessor.resolve(any(), "백엔드 개발자 (결제)") } returns resolved
            every { processingQuery.findStuckWithLlmResult(any(), any(), any()) } returns listOf(stuckProcessing())

            scheduler.recoverStuckProcessing()

            verify {
                summaryWriteService.createWithOutbox(
                    any(),
                    3L,
                    match { it.brandPositionId == 7L && it.title == "백엔드 개발자 (결제)" },
                    any(),
                    null,
                )
            }
            verify(exactly = 0) { jobSummaryRequestWriteService.failRequest(any()) }
        }

        @Test
        @DisplayName("이미 저장된 공고면 새로 만들지 않고 완료로 바꾼다")
        fun shouldReuseExistingSummary() {
            val processing = stuckProcessing()
            val processingId = processing.id
            every { postProcessor.resolve(any(), any()) } returns
                PostLlmProcessor.ResolvedEntities(mockk(), mockk(), mockk { every { id } returns 7L })
            every { processingQuery.findStuckWithLlmResult(any(), any(), any()) } returns listOf(processing)
            every { summaryWriteService.createWithOutbox(any(), any(), any(), any(), any()) } throws
                SnapshotAlreadySummarizedException(3L)

            scheduler.recoverStuckProcessing()

            verify { summaryWriteService.completeWithExistingSummary(processingId, 3L) }
            verify(exactly = 0) { jobSummaryRequestWriteService.failRequest(any()) }
        }

        private fun stuckProcessing(): JdSummaryProcessing {
            val result =
                JobSummaryLlmResult(
                    llmProvider = LlmProvider.NONE,
                    brandName = "예시회사",
                    positionName = "Backend Engineer",
                    companyCandidate = null,
                    companyDomain = CompanyDomain.OTHER,
                    companySize = CompanySize.UNKNOWN,
                    careerType = CareerType.NEW,
                    careerYears = null,
                    summary = "s",
                    responsibilities = "r",
                    requiredQualifications = "q",
                    preferredQualifications = null,
                    techStack = null,
                    recruitmentProcess = null,
                    insight = JobSummaryInsightResult(null, null, null, null, null, null, null, null, null, null),
                )
            val processingId = UUID.randomUUID()
            return mockk(relaxed = true) {
                every { id } returns processingId
                every { llmResultJson } returns objectMapper.writeValueAsString(result)
                every { jobSnapshotId } returns 3L
                every { commandBrandName } returns "예시회사"
                every { commandPositionName } returns "백엔드 개발자 (결제)"
            }
        }
    }

    @Nested
    @DisplayName("markAsFailedIfExhausted는")
    inner class MarkAsFailedIfExhaustedTest {
        @Test
        @DisplayName("processing을 FAILED로 마킹하고 update한다")
        fun shouldMarkFailedAndUpdate() {
            val processingId = UUID.randomUUID()
            val processing = mockk<JdSummaryProcessing>(relaxed = true)
            every { processing.id } returns processingId
            every { processing.status } returns JdSummaryProcessingStatus.SUMMARIZING

            every { jobSummaryRequestWriteService.failRequest(processingId.toString()) } returns null

            scheduler.markAsFailedIfExhausted(processing, RuntimeException("복구 실패"))

            verify { processing.markFailed("RECOVERY_FAILED", any()) }
            verify { processingCommand.update(processing) }
        }

        @Test
        @DisplayName("요청자 memberId가 있으면 SSE 실패 알림을 전송한다")
        fun shouldSendSseWhenMemberIdExists() {
            val processingId = UUID.randomUUID()
            val processing = mockk<JdSummaryProcessing>(relaxed = true)
            every { processing.id } returns processingId
            every { processing.status } returns JdSummaryProcessingStatus.SUMMARIZING

            every {
                jobSummaryRequestWriteService.failRequest(processingId.toString())
            } returns 999L

            scheduler.markAsFailedIfExhausted(processing, RuntimeException("오류"))

            verify {
                sseEmitterManager.send(
                    memberId = 999L,
                    eventName = "JOB_SUMMARY_FAILED",
                    data =
                        match<Map<String, Any>> { payload ->
                            payload["requestId"] == processingId.toString() &&
                                payload["errorCode"] == "RECOVERY_FAILED" &&
                                payload["retryable"] == false
                        },
                )
            }
        }

        @Test
        @DisplayName("요청자 memberId가 null이면 SSE 알림을 전송하지 않는다")
        fun shouldNotSendSseWhenNoMemberId() {
            val processingId = UUID.randomUUID()
            val processing = mockk<JdSummaryProcessing>(relaxed = true)
            every { processing.id } returns processingId
            every { processing.status } returns JdSummaryProcessingStatus.SUMMARIZING

            every { jobSummaryRequestWriteService.failRequest(processingId.toString()) } returns null

            scheduler.markAsFailedIfExhausted(processing, RuntimeException("오류"))

            verify(exactly = 0) { sseEmitterManager.send(any(), any(), any()) }
        }
    }
}
