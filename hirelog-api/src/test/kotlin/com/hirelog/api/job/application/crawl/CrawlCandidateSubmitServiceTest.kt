package com.hirelog.api.job.application.crawl

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.hirelog.api.common.domain.LlmProvider
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import com.hirelog.api.job.application.intake.JdIntakePolicy
import com.hirelog.api.job.application.intake.model.DuplicateDecision
import com.hirelog.api.job.application.intake.model.DuplicateReason
import com.hirelog.api.job.application.intake.model.IntakeHashes
import com.hirelog.api.job.application.snapshot.port.JobSnapshotCommand
import com.hirelog.api.job.application.summary.JobSummaryWriteService
import com.hirelog.api.job.application.summary.pipeline.PostLlmProcessor
import com.hirelog.api.job.application.summary.pipeline.RuleBasedJobSummarizer
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.view.JobSummaryLlmResult
import com.hirelog.api.job.domain.model.CrawlCandidate
import com.hirelog.api.job.domain.model.JobSnapshot
import com.hirelog.api.job.domain.type.CareerType
import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import com.hirelog.api.job.domain.type.JobSourceType
import com.hirelog.api.job.domain.type.RecruitmentPeriodType
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDate

@DisplayName("CrawlCandidateSubmitService 테스트")
class CrawlCandidateSubmitServiceTest {

    private lateinit var command: CrawlCandidateCommand
    private lateinit var summaryQuery: JobSummaryQuery
    private lateinit var intakePolicy: JdIntakePolicy
    private lateinit var snapshotCommand: JobSnapshotCommand
    private lateinit var postProcessor: PostLlmProcessor
    private lateinit var incidentService: IncidentWriteService
    private lateinit var service: CrawlCandidateSubmitService

    private val objectMapper = jacksonObjectMapper()
    private val url = "https://www.wanted.co.kr/wd/404345"
    private val title = "AI 전환 전략가 (Echo FDE)"
    private val detail: Map<String, Any?> =
        objectMapper.readValue(javaClass.getResource("/crawl/wanted_detail.json")!!)

    @BeforeEach
    fun setUp() {
        command = mockk(relaxed = true)
        summaryQuery = mockk()
        intakePolicy = mockk()
        snapshotCommand = mockk(relaxed = true)
        postProcessor = mockk(relaxed = true)
        incidentService = mockk(relaxed = true)
        service = CrawlCandidateSubmitService(
            command, WantedPostingMapper(objectMapper), RuleBasedJobSummarizer(),
            summaryQuery, intakePolicy, snapshotCommand, postProcessor, incidentService
        )

        every { summaryQuery.existsBySourceUrl(url) } returns false
        every { intakePolicy.generateIntakeHashes(any()) } returns IntakeHashes("hash", 1L, "core")
        every { intakePolicy.findHashDuplicate("hash") } returns null
    }

    private fun givenPending(detail: Map<String, Any?>? = this.detail): CrawlCandidate =
        CrawlCandidate.create(url, "WANTED", "예시회사", title, detail).also {
            every { command.findPendingForSubmit(1L) } returns it
        }

    private fun verifyNothingStored() =
        verify(exactly = 0) { postProcessor.executeForAdmin(any(), any(), any(), any()) }

    @Test
    @DisplayName("새 공고는 LLM 없이 원본 그대로 저장하고 SUBMITTED 로 바꾼다")
    fun storesNewPosting() {
        val c = givenPending()
        val result = slot<JobSummaryLlmResult>()
        every { postProcessor.executeForAdmin(any(), capture(result), title, url) } returns mockk(relaxed = true)

        assertThat(service.submit(1L)).isTrue()

        assertThat(c.status).isEqualTo(CrawlCandidateStatus.SUBMITTED)
        assertThat(result.captured.llmProvider).isEqualTo(LlmProvider.NONE)
        assertThat(result.captured.positionName).isEqualTo("AX Consultant")
        assertThat(result.captured.careerType).isEqualTo(CareerType.EXPERIENCED)
        assertThat(result.captured.careerYears).isEqualTo("5년 이상")
        assertThat(result.captured.techStack).isEqualTo("kafka, python")
        verify { command.save(c) }
    }

    @Test
    @DisplayName("원본 스냅샷에 출처, 날짜, 채용 기간을 남긴다")
    fun recordsSnapshot() {
        givenPending()
        val supplier = slot<JobSummaryWriteService.JobSnapshotCommand>()
        every { postProcessor.executeForAdmin(capture(supplier), any(), any(), any()) } returns mockk(relaxed = true)

        service.submit(1L)
        val snapshot = supplier.captured.save()

        assertThat(snapshot.sourceType).isEqualTo(JobSourceType.URL)
        assertThat(snapshot.sourceUrl).isEqualTo(url)
        assertThat(snapshot.openedDate).isEqualTo(LocalDate.of(2026, 12, 21))
        assertThat(snapshot.recruitmentPeriodType).isEqualTo(RecruitmentPeriodType.OPEN_ENDED)
        assertThat(snapshot.canonicalSections).containsKeys("responsibilities", "requirements")
        verify { snapshotCommand.record(snapshot) }
    }

    @Test
    @DisplayName("본문이 같아도 회사나 제목이 다르면 다른 공고로 본다")
    fun hashIncludesTitle() {
        givenPending()
        val hashed = slot<Map<String, List<String>>>()
        every { intakePolicy.generateIntakeHashes(capture(hashed)) } returns IntakeHashes("hash", 1L, "core")

        service.submit(1L)

        assertThat(hashed.captured["title"]).containsExactly("예시회사", title)
    }

    @Test
    @DisplayName("이미 저장된 URL 은 DUPLICATE 로 바꾼다")
    fun duplicateUrl() {
        val c = givenPending()
        every { summaryQuery.existsBySourceUrl(url) } returns true

        service.submit(1L)

        assertThat(c.status).isEqualTo(CrawlCandidateStatus.DUPLICATE)
        verifyNothingStored()
    }

    @Test
    @DisplayName("내용이 같은 공고가 있으면 DUPLICATE 로 바꾼다")
    fun duplicateContent() {
        val c = givenPending()
        every { intakePolicy.findHashDuplicate("hash") } returns
            DuplicateDecision.Duplicate(DuplicateReason.HASH, 7L, 8L)

        service.submit(1L)

        assertThat(c.status).isEqualTo(CrawlCandidateStatus.DUPLICATE)
        verifyNothingStored()
    }

    @Test
    @DisplayName("스냅샷만 남은 공고는 그 스냅샷을 다시 쓴다")
    fun reusesOrphanSnapshot() {
        givenPending()
        val existing = mockk<JobSnapshot>()
        val supplier = slot<JobSummaryWriteService.JobSnapshotCommand>()
        every { intakePolicy.findHashDuplicate("hash") } returns DuplicateDecision.Reprocessable(7L)
        every { snapshotCommand.findById(7L) } returns existing
        every { postProcessor.executeForAdmin(capture(supplier), any(), any(), any()) } returns mockk(relaxed = true)

        service.submit(1L)

        assertThat(supplier.captured.save()).isSameAs(existing)
        verify(exactly = 0) { snapshotCommand.record(any()) }
    }

    @Test
    @DisplayName("상세 원본이 없으면 저장하지 않고 실패로 알린다")
    fun failsWithoutDetail() {
        givenPending(detail = null)

        assertThatThrownBy { service.submit(1L) }.isInstanceOf(IllegalArgumentException::class.java)
        verifyNothingStored()
    }

    @Test
    @DisplayName("다른 인스턴스가 잠갔거나 PENDING 이 아니면 저장하지 않는다")
    fun skipWhenNotLocked() {
        every { command.findPendingForSubmit(1L) } returns null

        assertThat(service.submit(1L)).isFalse()
        verifyNothingStored()
    }

    @Test
    @DisplayName("실패 기록은 잠금 조회로 얻은 PENDING 행의 시도 횟수를 올린다")
    fun recordFailure() {
        val c = givenPending()

        service.recordFailure(1L, "boom")

        assertThat(c.attemptCount).isEqualTo(1)
        assertThat(c.lastError).isEqualTo("boom")
        verify { command.save(c) }
        verify(exactly = 0) { incidentService.raise(any(), any(), any()) }
    }

    @Test
    @DisplayName("이어서 실패하면 장애로 남기고 포기하지 않는다")
    fun raisesIncidentAndKeepsRetrying() {
        val c = givenPending()

        repeat(CrawlCandidate.ALERT_ATTEMPTS) { service.recordFailure(1L, "boom") }

        assertThat(c.status).isEqualTo(CrawlCandidateStatus.PENDING)
        verify(exactly = 1) { incidentService.raise(IncidentKind.POSTING_STORE_FAILED, any(), any()) }
    }

    @Test
    @DisplayName("다른 인스턴스가 이미 SUBMITTED 로 바꿨거나 잠갔으면 실패를 기록하지 않는다")
    fun recordFailureSkipsWhenNotPending() {
        every { command.findPendingForSubmit(1L) } returns null

        service.recordFailure(1L, "boom")

        verify(exactly = 0) { command.save(any()) }
        verify(exactly = 0) { command.findById(any()) }
    }
}
