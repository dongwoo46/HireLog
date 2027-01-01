package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanySearchCriteria

/** 회사 목록 거르기 */
data class CompanyListFilter(
    val metrics: CompanyMetricCondition = CompanyMetricCondition(),
    /** 원티드 업종 그대로. 이름에 쉼표가 들어 하나만 받음 */
    val industry: String? = null,
) {
    fun toCriteria() =
        CompanySearchCriteria(
            industry = industry,
            employees = metrics.employees.map { it.values },
            sales = metrics.sales.map { it.values },
            minSalary = metrics.minSalary,
        )
}
