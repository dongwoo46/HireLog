package com.hirelog.api.job.application.summary

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.company.application.CompanyBriefReader
import com.hirelog.api.company.application.CompanyComparisonReader
import com.hirelog.api.company.application.CompanyCorporationReader
import com.hirelog.api.company.application.CompanyDetailReader
import com.hirelog.api.company.application.CompanyDisclosureReader
import com.hirelog.api.company.application.CompanyPensionReader
import com.hirelog.api.company.application.CompanySummaryReader
import com.hirelog.api.company.application.CompanyVentureReader
import com.hirelog.api.company.application.WantedCompanyReader
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.port.CompanySourceRecord
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanySourceStatus
import com.hirelog.api.company.application.view.VentureMark
import com.hirelog.api.company.domain.ChosenWorkplace
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.view.JobSummaryDetailView
import com.hirelog.api.job.domain.type.TechPractice
import com.hirelog.api.relation.application.jobpreference.CurrentCompanyService
import com.hirelog.api.relation.application.jobpreference.CurrentCompanySourceView
import com.hirelog.api.relation.application.jobpreference.CurrentCompanyView
import com.hirelog.api.relation.application.jobpreference.JobPreference
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@DisplayName("지금 회사와 공고 회사 비교 테스트")
class JobComparisonServiceTest {
    private val postings = mockk<JobSummaryQuery>()
    private val companies = mockk<CompanyInfoQuery>()
    private val preferences = mockk<JobPreferenceService>()
    private val currentCompanies = mockk<CurrentCompanyService>()
    private val mapper = jacksonObjectMapper()
    private val wanted = WantedCompanyReader(mapper)
    private val pension = CompanyPensionReader(mapper)
    private val corporation = CompanyCorporationReader(mapper)
    private val disclosure = CompanyDisclosureReader(mapper)
    private val summary = CompanySummaryReader(wanted, pension, corporation, disclosure)
    private val reader =
        CompanyComparisonReader(
            CompanyBriefReader(wanted, pension, corporation, disclosure, summary),
            summary,
            CompanyDetailReader(wanted, pension, corporation, disclosure, CompanyVentureReader(mapper)),
        )
    private val service = JobComparisonService(postings, companies, preferences, currentCompanies, reader)

    private val posting =
        JobSummaryDetailView(
            summaryId = 9,
            sourceUrl = "https://www.wanted.co.kr/wd/9",
            techStack = "Kotlin, Kafka",
            responsibilities = "• Kafka로 이벤트를 처리해요\n• CI/CD를 가꿔요",
            requiredQualifications = "하루 100만 건 처리 경험",
            summaryText = "누적 가입자 200만 명이 써요.",
        )

    private fun source(
        name: String,
        payload: String,
    ) = CompanySourceRecord(name, "FETCHED", payload, null, LocalDateTime.of(2026, 12, 1, 0, 0))

    private fun wantedSource(
        salary: Long,
        employees: Int,
        sales: Long,
    ) = source(
        "WANTED",
        """
        {"info": {"name": "회사", "foundedYear": 2019, "address": {"full_location": "서울특별시 강남구 테헤란로 1"}},
         "summary": {"detail": {}, "salary": {"salary": $salary}, "sales": {"total": $sales},
                     "employee": {"total": $employees, "hired": 7, "left": 3}}}
        """,
    )

    private val mine = CompanyRecord(1, "지금회사", listOf(wantedSource(salary = 50_000_000, employees = 45, sales = 6_000_000_000)), "WANTED")
    private val theirs =
        CompanyRecord(2, "공고회사", listOf(wantedSource(salary = 60_000_000, employees = 270, sales = 48_000_000_000)), "WANTED")

    @BeforeEach
    fun setUp() {
        every { postings.findDetailById(9, 7) } returns posting
        every { companies.findByPostingUrl(any()) } returns theirs
        every { companies.findById(1) } returns mine
        every { preferences.get(7) } returns
            JobPreference(skills = listOf("kotlin"), currentCompanyProfileId = 1, currentTechPractices = setOf(TechPractice.CI_CD))
        val collected = CurrentCompanySourceView(CompanyDataSource.WANTED, CompanySourceStatus.FETCHED)
        every { currentCompanies.get(7) } returns CurrentCompanyView(1, null, "지금회사", null, listOf(collected))
    }

    @Test
    @DisplayName("두 회사의 값과 차이, 새로 쓰게 될 기술과 해 볼 경험을 준다")
    fun compares() {
        val result = service.compare(9, 7)

        assertThat(result.mine!!.name).isEqualTo("지금회사")
        assertThat(result.theirs!!.name).isEqualTo("공고회사")
        assertThat(result.salaryDiff).isEqualTo(10_000_000)
        assertThat(result.employeesRatio).isEqualTo(6.0)
        assertThat(result.salesRatio).isEqualTo(8.0)
        assertThat(result.theirs!!.foundedYear).isEqualTo(2019)
        assertThat(result.theirs!!.turnover!!.hired).isEqualTo(7)
        assertThat(result.newSkills).containsExactly("Kafka")
        assertThat(result.sharedSkills).containsExactly("Kotlin")
        assertThat(result.practices.map { it.practice to it.have })
            .containsExactly(TechPractice.MESSAGE_QUEUE to false, TechPractice.CI_CD to true)
        assertThat(result.scaleSentences).containsExactly("하루 100만 건 처리 경험", "누적 가입자 200만 명이 써요.")
        assertThat(result.waiting).isFalse()
    }

    @Test
    @DisplayName("비교할 연봉을 적었으면 지금 회사의 평균 연봉 대신 견주고, 추정 연봉은 따로 둔다")
    fun usesBaseSalaryAndKeepsEstimateApart() {
        val estimated =
            source("ESTIMATE", """{"salary": 70000000, "month": "202611", "employees": 45, "amount": 1, "rate_permille": 95}""")
        every { preferences.get(7) } returns JobPreference(baseSalary = 40_000_000, currentCompanyProfileId = 1)
        every { companies.findById(1) } returns mine.copy(sources = mine.sources + estimated)

        val result = service.compare(9, 7)

        assertThat(result.baseSalary).isEqualTo(40_000_000)
        assertThat(result.salaryDiff).isEqualTo(20_000_000)
        val types = result.mine!!.metrics.map { it.type to it.value }
        assertThat(types).contains(CompanyMetricType.AVERAGE_SALARY to 50_000_000L, CompanyMetricType.ESTIMATED_SALARY to 70_000_000L)
    }

    @Test
    @DisplayName("입사와 퇴사는 국민연금의 최근 12달을 더하고, 벤처 확인은 기간으로 가른다")
    fun readsTurnoverAndVenture() {
        val months =
            (0 until 14).joinToString {
                val month = YearMonth.of(2026, 11).minusMonths(it.toLong()).format(DateTimeFormatter.ofPattern("yyyyMM"))
                "\"$month\": {\"employees\": 45, \"hired\": 2, \"left\": 1}"
            }
        val venture =
            source("VENTURE", """{"certificates": [{"벤처유효종료일": "${LocalDate.now()}"}], "listed_on": "2026-05-21"}""")
        val pensioned = theirs.copy(sources = theirs.sources + source("NPS", """{"months": {$months}}""") + venture)
        every { companies.findByPostingUrl(any()) } returns pensioned

        val result = service.compare(9, 7).theirs!!

        assertThat(result.turnover!!.months).isEqualTo(12)
        assertThat(result.turnover!!.hired).isEqualTo(24)
        assertThat(result.turnover!!.left).isEqualTo(12)
        assertThat(result.venture).isEqualTo(VentureMark.CERTIFIED)
    }

    @Test
    @DisplayName("지금 회사를 모으는 중이면 공고 회사만 주고 기다리는 중으로 알린다")
    fun waitsForRegistered() {
        every { preferences.get(7) } returns JobPreference()
        val pending = CurrentCompanySourceView(CompanyDataSource.WANTED, CompanySourceStatus.PENDING)
        every { currentCompanies.get(7) } returns CurrentCompanyView(null, "77", null, null, listOf(pending))

        val result = service.compare(9, 7)

        assertThat(result.mine).isNull()
        assertThat(result.waiting).isTrue()
        assertThat(result.notFound).isFalse()
        assertThat(result.theirs!!.name).isEqualTo("공고회사")
        assertThat(result.salaryDiff).isNull()
        assertThat(result.employeesRatio).isNull()
    }

    @Test
    @DisplayName("고른 사업장은 프로필이 있어도 읽은 출처가 없으면 기다리는 중이다")
    fun waitsForChosenWorkplace() {
        every { companies.findById(1) } returns mine.copy(sources = emptyList())
        val pending = CurrentCompanySourceView(CompanyDataSource.NPS, CompanySourceStatus.PENDING)
        every { currentCompanies.get(7) } returns CurrentCompanyView(1, null, "지금회사", null, listOf(pending))

        assertThat(service.compare(9, 7).waiting).isTrue()
    }

    @Test
    @DisplayName("모든 출처를 확인 못 했으면 모으는 중이 아니라 못 찾음이다")
    fun reportsNotFound() {
        every { preferences.get(7) } returns JobPreference()
        val missed = CurrentCompanySourceView(CompanyDataSource.WANTED, CompanySourceStatus.NO_MATCH)
        every { currentCompanies.get(7) } returns CurrentCompanyView(null, "77", null, null, listOf(missed))

        val result = service.compare(9, 7)

        assertThat(result.waiting).isFalse()
        assertThat(result.notFound).isTrue()
    }

    @Test
    @DisplayName("회사를 모르는 공고는 글에서 찾은 것만 준다")
    fun comparesWithoutCompany() {
        every { companies.findByPostingUrl(any()) } returns null

        val result = service.compare(9, 7)

        assertThat(result.theirs).isNull()
        assertThat(result.salaryDiff).isNull()
        assertThat(result.practices).isNotEmpty()
    }

    @Test
    @DisplayName("없는 공고는 거절한다")
    fun rejectsUnknownPosting() {
        every { postings.findDetailById(404, 7) } returns null

        assertThatThrownBy { service.compare(404, 7) }.isInstanceOf(EntityNotFoundException::class.java)
    }
}
