package com.hirelog.api.job.application.summary

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.domain.LlmProvider
import com.hirelog.api.job.application.jdsummaryprocessing.port.JdSummaryProcessingQuery
import com.hirelog.api.job.application.jobsummaryprocessing.JdSummaryProcessingWriteService
import com.hirelog.api.job.application.summary.command.JobSummaryGenerateCommand
import com.hirelog.api.job.application.summary.pipeline.PipelineErrorHandler
import com.hirelog.api.job.application.summary.pipeline.PostLlmProcessor
import com.hirelog.api.job.application.summary.pipeline.PreLlmProcessor
import com.hirelog.api.job.application.summary.pipeline.RuleBasedJobSummarizer
import com.hirelog.api.job.domain.model.JdSummaryProcessing
import com.hirelog.api.job.domain.type.JdSummaryProcessingStatus
import com.hirelog.api.job.domain.type.JobSourceType
import com.hirelog.api.job.domain.type.RecruitmentPeriodType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.context.ApplicationEventPublisher
import java.util.UUID
import java.util.concurrent.Executor

@DisplayName("JdSummaryGenerationFacade 테스트")
class JdSummaryGenerationFacadeTest {

    private lateinit var facade: JdSummaryGenerationFacade
    private lateinit var preLlm: PreLlmProcessor
    private lateinit var postLlm: PostLlmProcessor
    private lateinit var errorHandler: PipelineErrorHandler
    private lateinit var processingWriteService: JdSummaryProcessingWriteService
    private lateinit var processingQuery: JdSummaryProcessingQuery
    private lateinit var objectMapper: ObjectMapper
    private lateinit var eventPublisher: ApplicationEventPublisher

    // 동기 실행 Executor (테스트에서 비동기 제어용)
    private val syncExecutor = Executor { it.run() }

    private val processingId = UUID.randomUUID()
    private val command = JobSummaryGenerateCommand(
        requestId = processingId.toString(),
        brandName = "Toss",
        positionName = "Backend Engineer",
        source = JobSourceType.TEXT,
        sourceUrl = null,
        canonicalMap = mapOf(
            "responsibilities" to listOf("서버 개발"),
            "requirements" to listOf("Kotlin 경험")
        ),
        recruitmentPeriodType = RecruitmentPeriodType.UNKNOWN,
        openedDate = null,
        closedDate = null,
        skills = emptyList(),
        occurredAt = System.currentTimeMillis()
    )

    private val preResult = PreLlmProcessor.PreLlmResult(
        snapshotId = 10L,
        positionCandidates = emptyList(),
        existCompanies = emptyList()
    )

    @BeforeEach
    fun setUp() {
        preLlm = mockk()
        postLlm = mockk(relaxed = true)
        errorHandler = mockk(relaxed = true)
        processingWriteService = mockk(relaxed = true)
        processingQuery = mockk()
        objectMapper = mockk()
        eventPublisher = mockk(relaxed = true)

        val processing = mockk<JdSummaryProcessing>(relaxed = true)
        every { processing.id } returns processingId
        every { processing.status } returns JdSummaryProcessingStatus.RECEIVED

        every { processingQuery.findById(processingId) } returns processing
        every { objectMapper.writeValueAsString(any()) } returns "{}"

        facade = JdSummaryGenerationFacade(
            preLlm, RuleBasedJobSummarizer(), postLlm, errorHandler,
            processingWriteService, processingQuery, objectMapper, eventPublisher, syncExecutor
        )
    }

    @Nested
    @DisplayName("execute는")
    inner class ExecuteTest {

        @Test
        @DisplayName("preLlm이 null을 반환하면 저장하지 않고 완료된 Future를 반환한다")
        fun shouldSkipWhenPreLlmReturnsNull() {
            every { preLlm.execute(processingId, command) } returns null

            facade.execute(command).get()

            verify(exactly = 0) { postLlm.execute(any(), any(), any(), any()) }
            verify(exactly = 0) { errorHandler.handle(any(), any(), any(), any()) }
        }

        @Test
        @DisplayName("preLlm에서 예외 발생 시 errorHandler를 호출하고 Future를 반환한다")
        fun shouldCallErrorHandlerWhenPreLlmThrows() {
            every { preLlm.execute(processingId, command) } throws RuntimeException("pre-llm error")

            facade.execute(command).get()

            verify { errorHandler.handle(processingId, any(), command.requestId, "PRE_LLM") }
            verify(exactly = 0) { postLlm.execute(any(), any(), any(), any()) }
        }

        @Test
        @DisplayName("정상 흐름에서 LLM 없이 만든 결과를 저장하고 postLlm을 호출한다")
        fun shouldExecuteFullPipelineOnSuccess() {
            every { preLlm.execute(processingId, command) } returns preResult

            facade.execute(command).get()

            verify { processingWriteService.saveLlmResult(processingId, "{}", "Toss", "Backend Engineer") }
            verify {
                postLlm.execute(
                    10L,
                    match { it.llmProvider == LlmProvider.NONE && it.responsibilities == "서버 개발" },
                    processingId,
                    command
                )
            }
            verify(exactly = 0) { errorHandler.handle(any(), any(), any(), any()) }
        }

        @Test
        @DisplayName("필수 구역이 없어 변환에 실패하면 errorHandler를 호출한다")
        fun shouldCallErrorHandlerWhenSummarizeFails() {
            val broken = command.copy(canonicalMap = mapOf("responsibilities" to listOf("서버 개발")))
            every { preLlm.execute(processingId, broken) } returns preResult

            facade.execute(broken).get()

            verify { errorHandler.handle(processingId, any(), command.requestId, "SUMMARIZE") }
            verify(exactly = 0) { postLlm.execute(any(), any(), any(), any()) }
        }
    }
}
