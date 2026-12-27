package com.hirelog.api.company.application.view

import com.hirelog.api.job.domain.type.CompanyDomain

/** 비교표의 한 회사. 모르는 값은 null */
data class ComparedCompanyView(
    val id: Long,
    val name: String,
    /** 평균 연봉과 추정 연봉은 서로 다른 항목 */
    val metrics: List<CompanyMetricView>,
    val salesGrowthPercent: Int?,
    val employeeGrowth: EmployeeGrowthView?,
    val turnover: TurnoverView?,
    val domain: CompanyDomain?,
    val foundedYear: Int?,
    val address: String?,
    val venture: VentureMark?,
)

/** 최근 months 달의 입사자와 퇴사자 */
data class TurnoverView(
    val hired: Long,
    val left: Long,
    val months: Int,
)

enum class VentureMark {
    /** 유효 기간 안의 벤처 확인이 있음 */
    CERTIFIED,

    /** 확인서가 있지만 기간이 끝남 */
    EXPIRED,
    NOT_LISTED,
}
