package com.hirelog.api.company.application.view

import com.hirelog.api.job.domain.type.CompanyDomain

/** 공고 카드에 보일 회사. 모르는 값은 null */
data class CompanyBriefView(
    val id: Long,
    val name: String,
    /** 회사가 쓴 소개글의 첫 문장 */
    val intro: String?,
    val domain: CompanyDomain?,
    /** 항목마다 한 출처만 고른 대표값 */
    val metrics: List<CompanyMetricView>,
    /** 마지막 해 매출의 앞 해 대비 증가율(%) */
    val salesGrowthPercent: Int?,
    val employeeGrowth: EmployeeGrowthView?,
    val industry: String? = null,
) {
    fun valueOf(type: CompanyMetricType): Long? = metrics.find { it.type == type }?.value
}

data class EmployeeGrowthView(
    val percent: Int,
    /** 비교한 두 달의 간격 */
    val months: Int,
)
