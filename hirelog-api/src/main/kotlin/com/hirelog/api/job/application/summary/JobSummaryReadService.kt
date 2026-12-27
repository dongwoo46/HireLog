package com.hirelog.api.job.application.summary

import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.query.JobCardConditions
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.view.JobSummaryAdminView
import com.hirelog.api.job.application.summary.view.JobSummaryDetailView
import com.hirelog.api.member.application.port.MemberQuery
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service

/**
 * JobSummary Read Service
 *
 * 책임:
 * - JobSummary 조회 유스케이스 처리
 * - Controller가 infra 레이어(OpenSearch)를 직접 참조하지 않도록 격리
 *
 * 설계:
 * - search: OpenSearch 검색 후 DB two-query로 사용자 저장 상태 enrichment
 * - getDetail: JPA 단건 조회 (저장 상태 포함 이미 처리됨)
 *
 * Cross-domain 참조:
 * - 회원별 값과 회사 값은 JobCardReader 가 읽어 붙임
 */
@Service
class JobSummaryReadService(
    private val jobSummaryQuery: JobSummaryQuery,
    private val searchPort: JobSearchPort,
    private val idResolver: PostingIdResolver,
    private val cardReader: JobCardReader,
    private val preferenceService: JobPreferenceService,
    private val memberQuery: MemberQuery,
) {
    fun search(
        query: JobSummarySearchQuery,
        memberId: Long?,
    ): JobSummarySearchResult {
        if (query.conditions.needsMember && memberId == null) {
            throw BusinessException(BusinessErrorCode.LOGIN_REQUIRED)
        }
        val result = searchPort.search(resolve(query, memberId))
        return if (memberId == null) result else result.copy(items = cardReader.attach(result.items, memberId))
    }

    private fun resolve(
        query: JobSummarySearchQuery,
        memberId: Long?,
    ): JobSummarySearchQuery {
        val conditions = query.conditions
        if (conditions == JobCardConditions() && memberId == null) return query
        return query.copy(
            postingIds = idResolver.resolve(conditions, memberId),
            skills = if (conditions.matchesMySkills) preferenceService.get(checkNotNull(memberId)).skills else null,
            memberYears = if (conditions.matchesMyYears) yearsOf(checkNotNull(memberId)) else null,
        )
    }

    private fun yearsOf(memberId: Long): IntRange = memberQuery.findDetailById(memberId)?.careerYears?.let { it..it } ?: IntRange.EMPTY

    fun searchTechStacks(
        keyword: String?,
        size: Int,
    ): List<String> = searchPort.searchTechStacks(keyword, size)

    fun getDetail(
        jobSummaryId: Long,
        memberId: Long?,
    ): JobSummaryDetailView? = jobSummaryQuery.findDetailById(jobSummaryId, memberId)

    fun getDetailAdmin(jobSummaryId: Long): JobSummaryDetailView? = jobSummaryQuery.findDetailByIdAdmin(jobSummaryId)

    fun searchAdmin(
        isActive: Boolean?,
        brandName: String?,
        page: Int,
        size: Int,
    ): Page<JobSummaryAdminView> {
        require(page >= 0) { "page must be >= 0" }
        require(size in 1..100) { "size must be in 1..100" }
        return jobSummaryQuery.searchAdmin(isActive, brandName, PageRequest.of(page, size))
    }
}
