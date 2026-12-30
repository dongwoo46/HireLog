package com.hirelog.api.job.presentation.controller.dto.request

import com.hirelog.api.company.application.EmployeeRange
import com.hirelog.api.company.application.SalesRange
import com.hirelog.api.job.application.summary.query.DeadlineFilter
import com.hirelog.api.job.application.summary.query.JobCardConditions
import com.hirelog.api.job.application.summary.query.JobRegion
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery.SortBy
import com.hirelog.api.job.application.summary.query.RatingFilter
import com.hirelog.api.job.domain.type.CareerType
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.job.domain.type.PostingStatus
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendLevel
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import java.time.LocalDate

data class JobSummarySearchReq(
    val keyword: String? = null,
    val careerType: String? = null,
    val careerTypes: List<String>? = null,
    val brandId: Long? = null,
    val companyId: Long? = null,
    val positionId: Long? = null,
    val brandPositionId: Long? = null,
    val positionCategoryId: Long? = null,
    val brandIds: List<Long>? = null,
    val companyIds: List<Long>? = null,
    val positionIds: List<Long>? = null,
    val brandPositionIds: List<Long>? = null,
    val positionCategoryIds: List<Long>? = null,
    val brandName: String? = null,
    val positionName: String? = null,
    val brandPositionName: String? = null,
    val positionCategoryName: String? = null,
    val brandNames: List<String>? = null,
    val positionNames: List<String>? = null,
    val brandPositionNames: List<String>? = null,
    val positionCategoryNames: List<String>? = null,
    val techStacks: List<String>? = null,
    val companyDomains: List<String>? = null,
    val companySizes: List<String>? = null,
    val cursor: String? = null,
    val size: Int = 20,
    val sortBy: String = "CREATED_AT_DESC",
    /** 추천순에서 줄 세울 카테고리. 비우면 종합 */
    val recommendCategory: RecommendCategory? = null,
    /** 강추, 추천. 비우면 가리지 않음 */
    val recommendLevels: List<RecommendLevel>? = null,
    /** 등록일 범위(yyyy-MM-dd). 두 날짜 모두 포함한다 */
    val createdFrom: LocalDate? = null,
    val createdTo: LocalDate? = null,
    /** OPEN 은 모집 중, CLOSED 는 마감. 비우면 전체 */
    val postingStatus: PostingStatus? = null,
    /** yearsTo 가 있으면 구간의 시작, 없으면 그 연차 하나 */
    val years: Int? = null,
    val yearsTo: Int? = null,
    val jobGroup: JobGroup? = null,
    val regions: List<JobRegion>? = null,
    val deadline: DeadlineFilter? = null,
    val interestLevels: List<CompanyInterestLevel>? = null,
    val ratings: List<RatingFilter>? = null,
    val domains: List<CompanyDomain>? = null,
    val employees: List<EmployeeRange>? = null,
    val sales: List<SalesRange>? = null,
    /** 원 단위 */
    val minSalary: Long? = null,
    val matchesMySkills: Boolean = false,
    val matchesMyYears: Boolean = false,
) {
    companion object {
        /** 화면의 «6년 이상» */
        private const val OPEN_YEARS = 6
    }

    private fun <T> merge(
        single: T?,
        multiple: List<T>?,
    ): List<T>? {
        val merged =
            buildList {
                if (single != null) add(single)
                multiple?.forEach { add(it) }
            }.distinct()
        return merged.takeIf { it.isNotEmpty() }
    }

    private fun normalizeStrings(values: List<String>?): List<String>? =
        values
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }

    fun toQuery(): JobSummarySearchQuery {
        val mergedCareerTypes =
            merge(careerType, careerTypes)
                ?.mapNotNull {
                    if (it.equals("ANY", ignoreCase = true)) {
                        null
                    } else {
                        runCatching { CareerType.valueOf(it) }.getOrNull()
                    }
                }?.distinct()
                ?.takeIf { it.isNotEmpty() }

        return JobSummarySearchQuery(
            keyword = keyword?.takeIf { it.isNotBlank() },
            careerTypes = mergedCareerTypes,
            brandIds = merge(brandId, brandIds),
            companyIds = merge(companyId, companyIds),
            positionIds = merge(positionId, positionIds),
            brandPositionIds = merge(brandPositionId, brandPositionIds),
            positionCategoryIds = merge(positionCategoryId, positionCategoryIds),
            brandNames = normalizeStrings(merge(brandName, brandNames)),
            positionNames = normalizeStrings(merge(positionName, positionNames)),
            brandPositionNames = normalizeStrings(merge(brandPositionName, brandPositionNames)),
            positionCategoryNames = normalizeStrings(merge(positionCategoryName, positionCategoryNames)),
            techStacks = normalizeStrings(techStacks),
            companyDomains = normalizeStrings(companyDomains),
            companySizes = normalizeStrings(companySizes),
            cursor = cursor,
            size = size.coerceIn(1, 100),
            sortBy = resolveSort(),
            recommendCategory = recommendCategory,
            recommendLevels = recommendLevels.orEmpty().toSet(),
            createdFrom = createdFrom,
            createdTo = createdTo,
            postingStatus = postingStatus,
            years = yearRange(),
            jobGroup = jobGroup,
            regions = regions?.takeIf { it.isNotEmpty() },
            deadline = deadline,
            conditions = toConditions(),
        )
    }

    private fun yearRange(): IntRange? {
        if (years == null && yearsTo == null) return null
        val from = years ?: 0
        val to = yearsTo ?: from
        require(from <= to) { "years must be <= yearsTo" }
        return from..(if (to >= OPEN_YEARS) Int.MAX_VALUE else to)
    }

    private fun resolveSort(): SortBy {
        val sort = runCatching { SortBy.valueOf(sortBy) }.getOrDefault(SortBy.CREATED_AT_DESC)
        val cannotSort =
            when (sort) {
                // 상시채용은 마감일이 없어 마감 임박순으로 줄 세울 수 없음
                SortBy.DEADLINE_ASC -> deadline == DeadlineFilter.OPEN_ENDED

                // 추천순에는 마감 공고가 없음
                SortBy.RECOMMENDED -> postingStatus == PostingStatus.CLOSED

                else -> false
            }
        return if (cannotSort) SortBy.CREATED_AT_DESC else sort
    }

    private fun toConditions() =
        JobCardConditions(
            interestLevels = interestLevels.orEmpty().toSet(),
            ratings = ratings.orEmpty().toSet(),
            domains = domains.orEmpty().toSet(),
            employees = employees.orEmpty().toSet(),
            sales = sales.orEmpty().toSet(),
            minSalary = minSalary,
            matchesMySkills = matchesMySkills,
            matchesMyYears = matchesMyYears,
        )
}
