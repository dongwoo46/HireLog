package com.hirelog.api.job.application.summary.query

import com.hirelog.api.job.domain.type.CareerType
import com.hirelog.api.job.domain.type.PostingStatus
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
) {
    enum class SortBy {
        CREATED_AT_DESC,
        CREATED_AT_ASC,
        RELEVANCE,
        SAVE_COUNT_DESC,
    }

    init {
        require(size in 1..100) { "size must be between 1 and 100" }
        require(createdFrom == null || createdTo == null || !createdFrom.isAfter(createdTo)) {
            "createdFrom must not be after createdTo"
        }
    }
}
