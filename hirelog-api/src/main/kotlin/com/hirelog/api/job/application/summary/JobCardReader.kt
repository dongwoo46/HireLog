package com.hirelog.api.job.application.summary

import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.CompanyBriefReader
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.member.application.port.MemberQuery
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import com.hirelog.api.relation.application.memberjobsummary.port.MemberJobSummaryQuery
import com.hirelog.api.relation.domain.type.MemberJobSummarySaveType
import org.springframework.stereotype.Component

/** 검색 결과에 회원별 값과 회사 값을 붙임. 공고 수와 상관없이 조회 횟수가 같음 */
@Component
class JobCardReader(
    private val memberJobSummaryQuery: MemberJobSummaryQuery,
    private val companyQuery: CompanyInfoQuery,
    private val briefReader: CompanyBriefReader,
    private val interestQuery: CompanyInterestQuery,
    private val preferenceService: JobPreferenceService,
    private val memberQuery: MemberQuery,
) {
    fun attach(
        items: List<JobSummarySearchItem>,
        memberId: Long,
    ): List<JobSummarySearchItem> {
        if (items.isEmpty()) return items
        val ids = items.map { it.id }.toSet()
        val states = memberJobSummaryQuery.findSavedStatesByJobSummaryIds(memberId, ids)
        val companies = companiesOf(ids)
        val interests = if (companies.isEmpty()) emptyMap() else interestQuery.findLevels(memberId)
        val judge = judgeOf(memberId)
        return items.map { item ->
            val state = states[item.id]
            val company = companies[item.id]
            item.copy(
                isSaved = state != null && state.saveType != MemberJobSummarySaveType.UNSAVED,
                memberJobSummaryId = state?.memberJobSummaryId,
                memberSaveType = state?.saveType?.name,
                rating = state?.rating,
                company = company,
                interestLevel = company?.let { interests[it.id] },
                judgement = judge.judge(item, company),
            )
        }
    }

    private fun companiesOf(postingIds: Set<Long>): Map<Long, CompanyBriefView> =
        readCompany { companyQuery.findByPostingIds(postingIds).mapValues { (_, company) -> briefReader.read(company) } }.orEmpty()

    // 회사 원본 하나가 깨져도 공고 목록은 열려야 함
    private fun <T> readCompany(read: () -> T?): T? = runCatching(read).onFailure { log.error("[JOB_CARD_COMPANY_FAILED]", it) }.getOrNull()

    private fun judgeOf(memberId: Long): JobJudge {
        val preference = preferenceService.get(memberId)
        return JobJudge(
            preference = preference,
            careerYears = memberQuery.findDetailById(memberId)?.careerYears,
            currentCompany = readCompany { preference.currentCompanyProfileId?.let(companyQuery::findById)?.let(briefReader::read) },
        )
    }
}
