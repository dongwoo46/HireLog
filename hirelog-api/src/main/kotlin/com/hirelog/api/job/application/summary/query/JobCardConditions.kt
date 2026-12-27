package com.hirelog.api.job.application.summary.query

import com.hirelog.api.company.application.CompanyMetricCondition
import com.hirelog.api.company.application.EmployeeRange
import com.hirelog.api.company.application.SalesRange
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.relation.domain.model.JobRating
import com.hirelog.api.relation.domain.type.CompanyInterestLevel

private const val MIDDLE_RATING = 3

/** DB 에서 공고 번호를 먼저 찾아야 하는 조건. 같은 줄은 하나라도, 다른 줄끼리는 모두 맞아야 함 */
data class JobCardConditions(
    val interestLevels: Set<CompanyInterestLevel> = emptySet(),
    val ratings: Set<RatingFilter> = emptySet(),
    val domains: Set<CompanyDomain> = emptySet(),
    val employees: Set<EmployeeRange> = emptySet(),
    val sales: Set<SalesRange> = emptySet(),
    val minSalary: Long? = null,
    /** 내 기술과 여러 개 겹치는 공고만 */
    val matchesMySkills: Boolean = false,
    /** 내 연차로 지원할 수 있는 공고만 */
    val matchesMyYears: Boolean = false,
) {
    val needsMember: Boolean
        get() = interestLevels.isNotEmpty() || ratings.isNotEmpty() || matchesMySkills || matchesMyYears

    val companyMetrics: CompanyMetricCondition
        get() = CompanyMetricCondition(employees, sales, minSalary)

    val usesCompanyMetrics: Boolean
        get() = companyMetrics != CompanyMetricCondition()
}

enum class RatingFilter(
    val totals: IntRange,
) {
    UNRATED(IntRange.EMPTY),
    HIGH(MIDDLE_RATING + 1..JobRating.MAX_SCORE),
    MIDDLE(MIDDLE_RATING..MIDDLE_RATING),
    LOW(JobRating.MIN_SCORE..<MIDDLE_RATING),
}

/** DB 에서 찾은 공고 번호. include 가 null 이면 가리지 않음 */
data class PostingIdFilter(
    val include: Set<Long>? = null,
    val exclude: Set<Long> = emptySet(),
)

enum class JobRegion { SEOUL, GYEONGGI, REMOTE }

enum class DeadlineFilter { WITHIN_7_DAYS, OPEN_ENDED }
