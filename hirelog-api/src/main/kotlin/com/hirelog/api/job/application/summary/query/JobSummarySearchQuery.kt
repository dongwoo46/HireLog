package com.hirelog.api.job.application.summary.query

import com.hirelog.api.job.domain.type.CareerType
import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.job.domain.type.PostingStatus
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendLevel
import java.time.LocalDate

data class JobSummarySearchQuery(
    val keyword: String? = null,
    val careerTypes: List<CareerType>? = null,
    val brandIds: List<Long>? = null,
    val companyIds: List<Long>? = null,
    val positionIds: List<Long>? = null,
    val brandPositionIds: List<Long>? = null,
    val positionCategoryIds: List<Long>? = null,
    val brandNames: List<String>? = null,
    val positionNames: List<String>? = null,
    val brandPositionNames: List<String>? = null,
    val positionCategoryNames: List<String>? = null,
    val techStacks: List<String>? = null,
    val companyDomains: List<String>? = null,
    val companySizes: List<String>? = null,
    val cursor: String? = null,
    val size: Int = 20,
    val sortBy: SortBy = SortBy.CREATED_AT_DESC,
    /** 등록일(createdAt) 범위. 두 날짜 모두 포함한다 */
    val createdFrom: LocalDate? = null,
    val createdTo: LocalDate? = null,
    /** 모집 중 또는 마감만 찾기. 비우면 전체 */
    val postingStatus: PostingStatus? = null,
    /** 이 연차 중 하나로 지원할 수 있는 공고. 연차를 모르는 공고도 남김 */
    val years: IntRange? = null,
    val jobGroup: JobGroup? = null,
    val regions: List<JobRegion>? = null,
    val deadline: DeadlineFilter? = null,
    val conditions: JobCardConditions = JobCardConditions(),
    /** 추천순에서 줄 세울 카테고리. 비우면 종합 */
    val recommendCategory: RecommendCategory? = null,
    /** 고른 추천 단계의 공고만. 비우면 가리지 않음 */
    val recommendLevels: Set<RecommendLevel> = emptySet(),
    /** conditions 를 DB 에서 푼 결과 */
    val postingIds: PostingIdFilter = PostingIdFilter(),
    /** 이 기술과 MIN_SKILL_MATCHES 개 이상 겹치는 공고 */
    val skills: List<String>? = null,
    /** 회원의 연차. 모르면 빈 범위 */
    val memberYears: IntRange? = null,
) {
    enum class SortBy {
        CREATED_AT_DESC,
        CREATED_AT_ASC,
        RELEVANCE,
        SAVE_COUNT_DESC,

        /** 마감일이 있고 지나지 않은 공고만, 가까운 순서 */
        DEADLINE_ASC,

        /** 저장된 추천 점수가 높은 순서. 마감 공고는 빠짐 */
        RECOMMENDED,
    }

    companion object {
        const val MIN_SKILL_MATCHES = 3
    }

    init {
        require(years == null || years.first >= 0) { "years must be >= 0" }
        require(size in 1..100) { "size must be between 1 and 100" }
        require(createdFrom == null || createdTo == null || !createdFrom.isAfter(createdTo)) {
            "createdFrom must not be after createdTo"
        }
    }
}
