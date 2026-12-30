package com.hirelog.api.recommend.application.feature

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.hirelog.api.company.application.CompanyBriefReader
import com.hirelog.api.company.application.CompanyFeatureReader
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanyFeatureView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import com.hirelog.api.job.application.summary.JobJudge
import com.hirelog.api.job.application.summary.MemberJudgeReader
import com.hirelog.api.job.application.summary.query.JudgementBasis
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.recommend.application.feature.port.RecommendFeatureStore
import com.hirelog.api.relation.application.jobpreference.JobPreference
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.sql.BatchUpdateException

@DisplayName("추천 재료 계산 테스트")
class RecommendFeatureServiceTest {
    private val store = mockk<RecommendFeatureStore>()
    private val companyQuery = mockk<CompanyInfoQuery>()
    private val briefReader = mockk<CompanyBriefReader>()
    private val featureReader = mockk<CompanyFeatureReader>()
    private val judgeReader = mockk<MemberJudgeReader>()
    private val service =
        RecommendFeatureService(store, RecommendFeatureWriteService(store), companyQuery, briefReader, featureReader, judgeReader)

    private val company = CompanyRecord(5, "예시회사", emptyList(), "WANTED")
    private val salary = CompanyMetricView(CompanyMetricType.AVERAGE_SALARY, 70, null, null)
    private val brief = CompanyBriefView(5, "예시회사", null, CompanyDomain.FINTECH, listOf(salary), null, null)
    private val feature = CompanyFeatureView(companyId = 5, domain = CompanyDomain.FINTECH, averageSalary = 70)
    private val saved = slot<Map<Long, RecommendFeature>>()

    private fun posting(
        id: Long,
        isOpen: Boolean = true,
    ) = FeaturePosting(id, listOf("Kotlin"), null, 3, 7, isOpen)

    @BeforeEach
    fun setUp() {
        every { store.findMemberIds() } returns listOf(7)
        every { store.findPostings() } returns listOf(posting(1), posting(2), posting(3, isOpen = false))
        every { store.upsert(7, capture(saved)) } returns 2
        every { companyQuery.findByPostingIds(any()) } returns mapOf(1L to company, 3L to company)
        every { briefReader.read(company) } returns brief
        every { featureReader.read(company, brief) } returns feature
        val preference = JobPreference(skills = listOf("Kotlin"), wantedDomains = setOf(CompanyDomain.FINTECH), baseSalary = 50)
        every { judgeReader.read(7) } returns JobJudge(preference, 5, null)
    }

    @Test
    @DisplayName("공고마다 회사 값과 비교값을 저장하고, 회사를 모르는 공고는 회사 값을 비운다")
    fun savesFeatures() {
        val result = service.refresh()

        assertThat(saved.captured.keys).containsExactly(1, 2, 3)
        assertThat(saved.captured.getValue(1).company).isEqualTo(feature)
        assertThat(
            saved.captured
                .getValue(1)
                .judgement.salaryDiff,
        ).isEqualTo(20)
        assertThat(
            saved.captured
                .getValue(1)
                .judgement.wantedDomain,
        ).isTrue()
        assertThat(saved.captured.getValue(1).basis).isEqualTo(JudgementBasis(CompanyDomain.FINTECH, 50))
        assertThat(saved.captured.getValue(2).company).isNull()
        assertThat(
            saved.captured
                .getValue(2)
                .judgement.matchedSkills,
        ).containsExactly("Kotlin")
        assertThat(result.changed).isEqualTo(2)
    }

    @Test
    @DisplayName("같은 회사는 한 번만 읽고, 채워진 비율은 열린 공고로만 센다")
    fun measuresCoverage() {
        val result = service.refresh()

        verify(exactly = 1) { featureReader.read(company, brief) }
        assertThat(result.openPostings).isEqualTo(2)
        assertThat(result.companies).isEqualTo(1)
        assertThat(result.salaryCompanies).isEqualTo(1)
        assertThat(result.filledPercent).containsEntry("averageSalary", 50).containsEntry("sales", 0).containsEntry("domain", 50)
    }

    @Test
    @DisplayName("읽지 못한 회사의 공고는 앞서 저장한 값을 지우지 않고 건너뛴다")
    fun skipsBrokenCompany() {
        every { briefReader.read(company) } throws IllegalStateException("broken")
        every { store.findCompanyIds(7) } returns mapOf(1L to 5L, 2L to null, 3L to 5L)

        val result = service.refresh()

        assertThat(saved.captured.keys).containsExactly(2)
        assertThat(result.brokenCompanies).isEqualTo(1)
    }

    @Test
    @DisplayName("회사가 바뀌었는데 새 회사를 못 읽으면 이전 회사 값을 비운다")
    fun clearsPreviousCompany() {
        every { briefReader.read(company) } throws IllegalStateException("broken")
        every { store.findCompanyIds(7) } returns mapOf(1L to 4L, 3L to 5L)

        service.refresh()

        assertThat(saved.captured.keys).containsExactly(1, 2)
        assertThat(saved.captured.getValue(1).company).isNull()
    }

    @Test
    @DisplayName("회원 하나를 계산하지 못해도 나머지 회원은 저장한다")
    fun isolatesMemberFailure() {
        every { store.findMemberIds() } returns listOf(6, 7)
        every { judgeReader.read(6) } throws IllegalStateException("broken")

        val result = service.refresh()

        assertThat(saved.captured.keys).containsExactly(1, 2, 3)
        assertThat(result.members).isEqualTo(2)
        assertThat(result.failedMembers).isEqualTo(1)
        assertThat(result.changed).isEqualTo(2)
    }

    @Test
    @DisplayName("저장 실패의 예외 메시지에는 넣은 값이 실려 로그에 종류만 남긴다")
    fun hidesSavedValuesFromLog() {
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val logger = LoggerFactory.getLogger("com.hirelog.api") as Logger
        logger.addAppender(appender)
        every { store.upsert(7, any()) } throws
            IllegalStateException("salaryDiff=20", BatchUpdateException("Batch entry salaryDiff=20", "57P01", intArrayOf()))

        try {
            service.refresh()
        } finally {
            logger.detachAppender(appender)
        }

        val event = appender.list.single { "RECOMMEND_MEMBER_FAILED" in it.message }
        assertThat(event.throwableProxy).isNull()
        assertThat(event.formattedMessage)
            .contains("IllegalStateException", "BatchUpdateException(57P01)")
            .doesNotContain("salaryDiff")
    }

    @Test
    @DisplayName("공고가 많으면 회사 원본을 나눠 읽고, 같은 회사는 한 번만 계산한다")
    fun readsCompaniesInChunks() {
        every { store.findPostings() } returns (1L..450L).map { posting(it) }
        every { companyQuery.findByPostingIds(any()) } answers { firstArg<Collection<Long>>().associateWith { company } }

        val result = service.refresh()

        verify(exactly = 3) { companyQuery.findByPostingIds(match { it.size <= 200 }) }
        verify(exactly = 1) { featureReader.read(company, brief) }
        assertThat(saved.captured).hasSize(450)
        assertThat(result.companies).isEqualTo(1)
    }

    @Test
    @DisplayName("파일을 올린 회원이 없어도 채워진 비율은 잰다")
    fun measuresWithoutMembers() {
        every { store.findMemberIds() } returns emptyList()

        assertThat(service.refresh().filledPercent).containsEntry("averageSalary", 50)
        verify(exactly = 0) { store.upsert(any(), any()) }
    }
}
