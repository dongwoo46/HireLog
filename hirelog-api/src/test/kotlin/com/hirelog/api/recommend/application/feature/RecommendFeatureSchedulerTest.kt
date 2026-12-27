package com.hirelog.api.recommend.application.feature

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.fasterxml.jackson.core.JsonParseException
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.application.PipelineRunWriteService
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.slf4j.LoggerFactory
import java.sql.SQLException

@DisplayName("추천 재료 스케줄러 테스트")
class RecommendFeatureSchedulerTest {
    private val service = mockk<RecommendFeatureService>()
    private val runs = mockk<PipelineRunWriteService>(relaxed = true)
    private val incidents = mockk<IncidentWriteService>(relaxed = true)
    private val scheduler = RecommendFeatureScheduler(service, runs, incidents, jacksonObjectMapper())
    private val kind = IncidentKind.RECOMMEND_FEATURE_FAILED

    private fun result(
        brokenCompanies: Int = 0,
        failedMembers: Int = 0,
    ) = FeatureRefresh(2, 1, 1, brokenCompanies, 1, failedMembers, 2, emptyMap())

    @BeforeEach
    fun start() {
        every { runs.start(PipelineRun.RECOMMEND_FEATURE) } returns 9
    }

    @Test
    @DisplayName("성공하면 결과를 남기고 열린 장애를 닫는다")
    fun succeeds() {
        every { service.refresh() } returns result()

        scheduler.refresh()

        verify { runs.finish(9, PipelineRunStatus.SUCCEEDED, match { it["changed"] == 2 }) }
        verify { incidents.resolveAutomatically(kind) }
    }

    @Test
    @DisplayName("어떤 예외든 실행을 실패로 닫고, 내용 없이 종류만 장애로 올린다")
    fun closesRunOnAnyException() {
        every { service.refresh() } throws JsonParseException(null, "password=secret")

        scheduler.refresh()

        val error = mapOf("error" to "JsonParseException")
        verify { runs.finish(9, PipelineRunStatus.FAILED, error) }
        verify { incidents.raise(kind, match { "secret" !in it }, error) }
    }

    @Test
    @DisplayName("실패 로그에는 원인의 종류까지 남기고 메시지에 실린 값은 남기지 않는다")
    fun hidesValuesFromFailureLog() {
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val logger = LoggerFactory.getLogger("com.hirelog.api") as Logger
        logger.addAppender(appender)
        every { service.refresh() } throws IllegalStateException("password=secret", SQLException("password=secret", "08006"))

        try {
            scheduler.refresh()
        } finally {
            logger.detachAppender(appender)
        }

        val event = appender.list.single { "RECOMMEND_FEATURE_FAILED" in it.message }
        assertThat(event.throwableProxy).isNull()
        assertThat(event.formattedMessage).contains("IllegalStateException", "SQLException(08006)").doesNotContain("secret")
    }

    @ParameterizedTest
    @CsvSource("1, 0", "0, 1")
    @DisplayName("읽지 못한 회사나 계산하지 못한 회원이 있으면 장애로 올린다")
    fun reportsPartialFailure(
        brokenCompanies: Int,
        failedMembers: Int,
    ) {
        every { service.refresh() } returns result(brokenCompanies, failedMembers)

        scheduler.refresh()

        val detail = mapOf("brokenCompanies" to brokenCompanies, "failedMembers" to failedMembers)
        verify { incidents.raise(kind, any(), detail) }
        verify(exactly = 0) { incidents.resolveAutomatically(any()) }
    }

    @ParameterizedTest
    @CsvSource("2, 2, FAILED", "2, 1, SUCCEEDED", "0, 0, SUCCEEDED")
    @DisplayName("회원을 모두 계산하지 못한 실행은 성공이 아니다")
    fun failsWhenEveryMemberFails(
        members: Int,
        failedMembers: Int,
        expected: PipelineRunStatus,
    ) {
        every { service.refresh() } returns result(failedMembers = failedMembers).copy(members = members)

        scheduler.refresh()

        verify { runs.finish(9, expected, match { it["failedMembers"] == failedMembers }) }
    }

    @ParameterizedTest
    @CsvSource("2, 2, false", "2, 1, true")
    @DisplayName("회원을 모두 계산하지 못했으면 장애 문구에 일부라고 적지 않는다")
    fun tellsWholeFailureFromPartial(
        members: Int,
        failedMembers: Int,
        isPartial: Boolean,
    ) {
        every { service.refresh() } returns result(failedMembers = failedMembers).copy(members = members)

        scheduler.refresh()

        verify { incidents.raise(kind, match { ("일부" in it) == isPartial }, any()) }
    }

    @Test
    @DisplayName("장애 기록을 닫지 못해도 성공한 실행을 실패로 바꾸지 않는다")
    fun keepsSuccessWhenReportFails() {
        every { service.refresh() } returns result()
        every { incidents.resolveAutomatically(kind) } throws IllegalStateException("db")

        assertThatThrownBy { scheduler.refresh() }.isInstanceOf(IllegalStateException::class.java)

        verify(exactly = 0) { runs.finish(9, PipelineRunStatus.FAILED, any()) }
    }
}
