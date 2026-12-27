package com.hirelog.api.job.application.summary

import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.CompanyBriefReader
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.recommend.application.ranking.RecommendationReader
import com.hirelog.api.recommend.domain.RecommendationBoard
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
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
    private val judgeReader: MemberJudgeReader,
    private val recommendationReader: RecommendationReader,
) {
    fun attach(
        items: List<JobSummarySearchItem>,
        memberId: Long,
        /** 추천을 보이지 않을 화면이면 null */
        board: RecommendationBoard?,
    ): List<JobSummarySearchItem> {
        if (items.isEmpty()) return items
        val ids = items.map { it.id }.toSet()
        val states = memberJobSummaryQuery.findSavedStatesByJobSummaryIds(memberId, ids)
        val companies = companiesOf(ids)
        val interests = if (companies.isEmpty()) emptyMap() else interestQuery.findLevels(memberId)
        val judge = judgeReader.read(memberId)
        val recommendations = board?.let { recommendationReader.readViews(memberId, it, ids) }.orEmpty()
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
                recommendation = recommendations[item.id],
            )
        }
    }

    private fun companiesOf(postingIds: Set<Long>): Map<Long, CompanyBriefView> =
        // 회사 원본 하나가 깨져도 공고 목록은 열려야 함
        runCatching { companyQuery.findByPostingIds(postingIds).mapValues { (_, company) -> briefReader.read(company) } }
            .onFailure { log.error("[JOB_CARD_COMPANY_FAILED]", it) }
            .getOrDefault(emptyMap())
}
