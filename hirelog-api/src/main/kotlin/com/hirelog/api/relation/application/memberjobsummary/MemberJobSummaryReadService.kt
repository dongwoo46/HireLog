package com.hirelog.api.relation.application.memberjobsummary

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.job.domain.type.HiringStage
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
import com.hirelog.api.relation.application.memberjobsummary.port.MemberJobSummaryQuery
import com.hirelog.api.relation.application.memberjobsummary.view.CoverLetterView
import com.hirelog.api.relation.application.memberjobsummary.view.HiringStageView
import com.hirelog.api.relation.application.memberjobsummary.view.MemberJobSummaryListView
import com.hirelog.api.relation.domain.type.HiringStageResult
import com.hirelog.api.relation.domain.type.MemberJobSummarySaveType
import org.springframework.stereotype.Service

/**
 * MemberJobSummary Read Service
 *
 * 책임:
 * - 조회 유스케이스 처리
 * - Read Port 위임
 *
 * 규칙:
 * - Entity 접근 금지
 * - 트랜잭션 직접 관리하지 않음
 */
@Service
class MemberJobSummaryReadService(
    private val query: MemberJobSummaryQuery,
    private val companyQuery: CompanyInfoQuery,
    private val interestQuery: CompanyInterestQuery,
) {
    fun getMySummaries(
        memberId: Long,
        saveType: MemberJobSummarySaveType?,
        brandName: String?,
        stage: HiringStage?,
        stageResult: HiringStageResult?,
        page: Int,
        size: Int,
    ): PagedResult<MemberJobSummaryListView> {
        val summaries =
            query.findMySummaries(
                memberId = memberId,
                saveType = saveType,
                brandName = brandName,
                stage = stage,
                stageResult = stageResult,
                page = page,
                size = size,
            )
        val companies = companyQuery.findByPostingIds(summaries.items.map { it.jobSummaryId })
        val levels = if (companies.isEmpty()) emptyMap() else interestQuery.findLevels(memberId)
        return summaries.map { summary ->
            val companyId = companies[summary.jobSummaryId]?.id
            summary.copy(companyProfileId = companyId, interestLevel = levels[companyId])
        }
    }

    fun getStages(
        memberId: Long,
        jobSummaryId: Long,
    ): List<HiringStageView> =
        query.findStages(
            memberId = memberId,
            jobSummaryId = jobSummaryId,
        )

    fun exists(
        memberId: Long,
        jobSummaryId: Long,
    ): Boolean =
        query.exists(
            memberId = memberId,
            jobSummaryId = jobSummaryId,
        )

    fun getCoverLetters(
        memberId: Long,
        jobSummaryId: Long,
    ): List<CoverLetterView> =
        query.findCoverLetters(
            memberId = memberId,
            jobSummaryId = jobSummaryId,
        )
}
