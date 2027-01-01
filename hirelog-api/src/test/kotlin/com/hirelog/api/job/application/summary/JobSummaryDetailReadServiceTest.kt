package com.hirelog.api.job.application.summary

import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.view.JobSummaryDetailView
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("JobSummaryDetailReadService 테스트")
class JobSummaryDetailReadServiceTest {
    private val jobSummaryQuery = mockk<JobSummaryQuery>()
    private val companies = mockk<CompanyInfoQuery>()
    private val interests = mockk<CompanyInterestQuery>()
    private val service = JobSummaryDetailReadService(jobSummaryQuery, companies, interests)
    private val detail = JobSummaryDetailView(summaryId = 42, sourceUrl = "https://example.com/1")

    @Test
    @DisplayName("로그인하면 회사 번호와 내 관심 단계를 붙인다")
    fun attachesInterest() {
        every { jobSummaryQuery.findDetailById(42L, 1L) } returns detail
        every { companies.findByPostingUrl("https://example.com/1") } returns CompanyRecord(5, "예시회사", emptyList(), "WANTED")
        every { interests.findLevels(1L) } returns mapOf(5L to CompanyInterestLevel.TOP)

        val result = service.getDetail(42L, 1L)!!

        assertThat(result.companyProfileId).isEqualTo(5)
        assertThat(result.interestLevel).isEqualTo(CompanyInterestLevel.TOP)
    }

    @Test
    @DisplayName("로그인하지 않았으면 회사와 관심을 읽지 않는다")
    fun skipsInterestForAnonymous() {
        every { jobSummaryQuery.findDetailById(42L, null) } returns detail

        assertThat(service.getDetail(42L, null)).isEqualTo(detail)
    }

    @Test
    @DisplayName("없는 공고는 null 이다")
    fun returnsNullForMissing() {
        every { jobSummaryQuery.findDetailById(42L, 1L) } returns null

        assertThat(service.getDetail(42L, 1L)).isNull()
    }
}
