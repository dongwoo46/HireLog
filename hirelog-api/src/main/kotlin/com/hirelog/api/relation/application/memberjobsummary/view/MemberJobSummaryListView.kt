package com.hirelog.api.relation.application.memberjobsummary.view

import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import com.hirelog.api.relation.domain.type.MemberJobSummarySaveType
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * MemberJobSummary 목록 조회 View
 */
data class MemberJobSummaryListView(
    val memberJobSummaryId: Long,
    val jobSummaryId: Long,
    val brandName: String,
    val positionName: String,
    val brandPositionName: String,
    val positionCategoryName: String,
    val saveType: MemberJobSummarySaveType,
    val careerType: String?,
    val companyDomain: String?,
    val companySize: String?,
    val createdAt: LocalDateTime,
    /** 공고를 등록한 시각 */
    val postedAt: LocalDateTime? = null,
    val closed: Boolean = false,
    val closedDate: LocalDate? = null,
    /** 수집한 회사 번호. 없으면 관심 단계를 매길 수 없음 */
    val companyProfileId: Long? = null,
    val interestLevel: CompanyInterestLevel? = null,
)
