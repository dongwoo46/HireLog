package com.hirelog.api.job.application.summary

import com.hirelog.api.company.application.CompanyBriefCatalog
import com.hirelog.api.company.application.CompanyBriefReader
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.query.EmployeeRange
import com.hirelog.api.job.application.summary.query.JobCardConditions
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.job.application.summary.query.RatingFilter
import com.hirelog.api.job.application.summary.query.SalesRange
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
import com.hirelog.api.relation.application.memberjobsummary.port.MemberJobSummaryQuery
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("조건에 맞는 공고 번호 찾기 테스트")
class PostingIdResolverTest {
    private val companyQuery = mockk<CompanyInfoQuery>()
    private val briefReader = mockk<CompanyBriefReader>()
    private val interestQuery = mockk<CompanyInterestQuery>()
    private val memberQuery = mockk<MemberJobSummaryQuery>()
    private val jobQuery = mockk<JobSummaryQuery>()
    private val catalog = CompanyBriefCatalog(companyQuery, briefReader)
    private val resolver = PostingIdResolver(companyQuery, catalog, interestQuery, memberQuery, jobQuery)

    // 회사 1은 공고 10, 11, 회사 2는 20, 회사 3은 30
    @BeforeEach
    fun setUp() {
        val companies =
            listOf(
                company(1, CompanyDomain.FINTECH, CompanyMetricType.EMPLOYEES to 49, CompanyMetricType.AVERAGE_SALARY to 50_000_000),
                company(2, CompanyDomain.GAME, CompanyMetricType.EMPLOYEES to 50, CompanyMetricType.ESTIMATED_SALARY to 60_000_000),
                company(3, null),
            )
        every { companyQuery.findAll() } returns companies.map { CompanyRecord(it.id, it.name, emptyList()) }
        every { briefReader.read(any()) } answers { companies.single { it.id == firstArg<CompanyRecord>().id } }
        every { companyQuery.findPostingIds(any()) } answers {
            firstArg<Collection<Long>>().flatMap { mapOf(1L to listOf(10L, 11L), 2L to listOf(20L), 3L to listOf(30L)).getValue(it) }
        }
        every { interestQuery.findLevels(7) } returns mapOf(1L to CompanyInterestLevel.TOP, 2L to CompanyInterestLevel.WATCHING)
        every { memberQuery.findRatedTotals(7) } returns mapOf(10L to 5, 20L to 3, 30L to 1)
        every { jobQuery.findIdsByCompanyDomains(any()) } returns setOf(99L)
    }

    private fun company(
        id: Long,
        domain: CompanyDomain?,
        vararg metrics: Pair<CompanyMetricType, Long>,
    ) = CompanyBriefView(id, "회사 $id", null, domain, metrics.map { CompanyMetricView(it.first, it.second, null, null) }, null, null)

    @Test
    @DisplayName("회사에서 읽은 도메인이 있으면 공고에 적힌 도메인으로는 찾지 않는다")
    fun prefersCompanyDomain() {
        every { jobQuery.findIdsByCompanyDomains(any()) } returns setOf(20L, 30L, 99L)

        assertThat(resolve(JobCardConditions(domains = setOf(CompanyDomain.FINTECH))).include).containsExactlyInAnyOrder(10, 11, 30, 99)
    }

    private fun resolve(conditions: JobCardConditions) = resolver.resolve(conditions, 7)

    @Test
    @DisplayName("안 매긴 공고를 고르면 고르지 않은 점수의 공고를 뺀다")
    fun filtersByRating() {
        assertThat(resolve(JobCardConditions(ratings = setOf(RatingFilter.HIGH)))).isEqualTo(PostingIdFilter(include = setOf(10)))
        assertThat(
            resolve(JobCardConditions(ratings = setOf(RatingFilter.UNRATED))),
        ).isEqualTo(PostingIdFilter(exclude = setOf(10, 20, 30)))
        assertThat(resolve(JobCardConditions(ratings = setOf(RatingFilter.UNRATED, RatingFilter.LOW))))
            .isEqualTo(PostingIdFilter(exclude = setOf(10, 20)))
    }

    @Test
    @DisplayName("관심 단계를 여러 개 고르면 하나라도 맞는 회사의 공고를 찾는다")
    fun filtersByInterest() {
        assertThat(resolve(JobCardConditions(interestLevels = setOf(CompanyInterestLevel.TOP))).include).containsExactlyInAnyOrder(10, 11)
        assertThat(resolve(JobCardConditions(interestLevels = CompanyInterestLevel.entries.toSet())).include)
            .containsExactlyInAnyOrder(10, 11, 20)
        assertThat(resolve(JobCardConditions(interestLevels = setOf(CompanyInterestLevel.INTERESTED))).include).isEmpty()
    }

    @Test
    @DisplayName("제외한 회사의 공고는 제외 단계를 고를 때만 나오고, 로그인하지 않으면 빼지 않는다")
    fun hidesExcludedCompanies() {
        every { interestQuery.findLevels(7) } returns mapOf(1L to CompanyInterestLevel.TOP, 2L to CompanyInterestLevel.EXCLUDED)

        assertThat(resolve(JobCardConditions())).isEqualTo(PostingIdFilter(exclude = setOf(20)))
        assertThat(resolve(JobCardConditions(ratings = setOf(RatingFilter.UNRATED, RatingFilter.MIDDLE))).exclude)
            .containsExactlyInAnyOrder(10, 20, 30)
        assertThat(resolve(JobCardConditions(interestLevels = setOf(CompanyInterestLevel.EXCLUDED))))
            .isEqualTo(PostingIdFilter(include = setOf(20)))
        assertThat(resolver.resolve(JobCardConditions(minSalary = 60_000_000), null)).isEqualTo(PostingIdFilter(include = setOf(20)))
    }

    @Test
    @DisplayName("회사 값이 없는 공고는 회사 조건에서 빠지고, 평균 연봉이 없으면 추정 연봉으로 거른다")
    fun filtersByCompany() {
        assertThat(resolve(JobCardConditions(employees = setOf(EmployeeRange.UNDER_50))).include).containsExactlyInAnyOrder(10, 11)
        assertThat(resolve(JobCardConditions(employees = setOf(EmployeeRange.FROM_50))).include).containsExactly(20)
        assertThat(resolve(JobCardConditions(minSalary = 60_000_000)).include).containsExactly(20)
        assertThat(resolve(JobCardConditions(sales = SalesRange.entries.toSet())).include).isEmpty()
    }

    @Test
    @DisplayName("도메인은 공고에 적힌 값도 찾고, 회사 수치와 함께 고르면 수치가 있는 공고만 남긴다")
    fun filtersByDomain() {
        val fintech = JobCardConditions(domains = setOf(CompanyDomain.FINTECH))
        assertThat(resolve(fintech).include).containsExactlyInAnyOrder(10, 11, 99)
        assertThat(resolve(fintech.copy(employees = setOf(EmployeeRange.UNDER_50))).include).containsExactlyInAnyOrder(10, 11)
    }

    @Test
    @DisplayName("다른 묶음끼리는 모두 맞아야 한다")
    fun intersectsGroups() {
        val conditions = JobCardConditions(interestLevels = setOf(CompanyInterestLevel.TOP), ratings = setOf(RatingFilter.HIGH))
        assertThat(resolve(conditions).include).containsExactly(10)
    }
}
