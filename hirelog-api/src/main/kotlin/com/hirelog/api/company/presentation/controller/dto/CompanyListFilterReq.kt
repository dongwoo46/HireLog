package com.hirelog.api.company.presentation.controller.dto

import com.hirelog.api.company.application.CompanyListFilter
import com.hirelog.api.company.application.CompanyMetricCondition
import com.hirelog.api.company.application.EmployeeRange
import com.hirelog.api.company.application.SalesRange

/** 회사 목록의 거르기 조건. 구간은 쉼표로 여러 개, 업종은 이름에 쉼표가 있어 하나 */
data class CompanyListFilterReq(
    val employees: Set<EmployeeRange>? = null,
    val sales: Set<SalesRange>? = null,
    val minSalary: Long? = null,
    val industry: String? = null,
) {
    fun toFilter() =
        CompanyListFilter(
            metrics = CompanyMetricCondition(employees.orEmpty(), sales.orEmpty(), minSalary),
            industry = industry?.takeIf(String::isNotBlank),
        )
}
