package com.hirelog.api.job.application.summary

import com.hirelog.api.job.application.summary.query.JobCardConditions
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.member.application.port.MemberQuery
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import org.springframework.stereotype.Component

/** 검색 색인이 모르는 조건을 공고 번호, 내 기술, 내 연차로 바꿈 */
@Component
class SearchConditionResolver(
    private val idResolver: PostingIdResolver,
    private val preferenceService: JobPreferenceService,
    private val memberQuery: MemberQuery,
) {
    fun resolve(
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
}
