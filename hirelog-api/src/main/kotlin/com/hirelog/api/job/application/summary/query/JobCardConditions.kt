package com.hirelog.api.job.application.summary.query

import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.relation.domain.model.JobRating
import com.hirelog.api.relation.domain.type.CompanyInterestLevel

private const val MIDDLE_RATING = 3
private const val EMPLOYEES_50 = 50L
private const val EMPLOYEES_300 = 300L
private const val EMPLOYEES_1000 = 1_000L
private const val WON_10B = 10_000_000_000L
private const val WON_100B = 100_000_000_000L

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

    val usesCompanyMetrics: Boolean
        get() = employees.isNotEmpty() || sales.isNotEmpty() || minSalary != null
}

enum class RatingFilter(
    val totals: IntRange,
) {
    UNRATED(IntRange.EMPTY),
    HIGH(MIDDLE_RATING + 1..JobRating.MAX_SCORE),
    MIDDLE(MIDDLE_RATING..MIDDLE_RATING),
    LOW(JobRating.MIN_SCORE..<MIDDLE_RATING),
}

enum class EmployeeRange(
    val values: LongRange,
) {
    UNDER_50(0L..<EMPLOYEES_50),
    FROM_50(EMPLOYEES_50..<EMPLOYEES_300),
    FROM_300(EMPLOYEES_300..<EMPLOYEES_1000),
    FROM_1000(EMPLOYEES_1000..Long.MAX_VALUE),
}

/** 원 단위 */
enum class SalesRange(
    val values: LongRange,
) {
    UNDER_10B(0L..<WON_10B),
    FROM_10B(WON_10B..<WON_100B),
    FROM_100B(WON_100B..Long.MAX_VALUE),
}

/** DB 에서 찾은 공고 번호. include 가 null 이면 가리지 않음 */
data class PostingIdFilter(
    val include: Set<Long>? = null,
    val exclude: Set<Long> = emptySet(),
)

/** 직무를 크게 나눈 값. 이름은 position_category 의 name 과 같음 */
enum class JobGroup(
    val categoryNames: List<String>,
) {
    DEVELOPMENT(
        listOf("IT / Software", "Data / AI", "Infrastructure / Platform", "Security / Quality", "IT Planning / Support"),
    ),
    PLANNING(listOf("Product / Planning")),
}

enum class JobRegion { SEOUL, GYEONGGI, REMOTE }

enum class DeadlineFilter { WITHIN_7_DAYS, OPEN_ENDED }
