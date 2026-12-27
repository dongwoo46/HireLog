package com.hirelog.api.job.application.summary

import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.view.JobSummaryDetailView
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
import org.springframework.stereotype.Service

/** 화면에 보이는 상세. 로그인하면 모은 회사 번호와 내 관심 단계를 붙임 */
@Service
class JobSummaryDetailReadService(
    private val jobSummaryQuery: JobSummaryQuery,
    private val companyQuery: CompanyInfoQuery,
    private val interestQuery: CompanyInterestQuery,
) {
    fun getDetail(
        jobSummaryId: Long,
        memberId: Long?,
    ): JobSummaryDetailView? {
        val detail = jobSummaryQuery.findDetailById(jobSummaryId, memberId)
        return if (detail == null || memberId == null) detail else withInterest(detail, memberId)
    }

    private fun withInterest(
        detail: JobSummaryDetailView,
        memberId: Long,
    ): JobSummaryDetailView {
        val companyId = detail.sourceUrl?.let(companyQuery::findByPostingUrl)?.id ?: return detail
        return detail.copy(companyProfileId = companyId, interestLevel = interestQuery.findLevels(memberId)[companyId])
    }
}
