package com.hirelog.api.company.application

import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanyMetricType

private const val EMPLOYEES_50 = 50L
private const val EMPLOYEES_300 = 300L
private const val EMPLOYEES_1000 = 1_000L
private const val WON_10B = 10_000_000_000L
private const val WON_100B = 100_000_000_000L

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

/** 회사 값 조건. 같은 항목은 하나라도, 다른 항목끼리는 모두 맞아야 함. 값이 없는 회사는 그 항목에 맞지 않음 */
data class CompanyMetricCondition(
    val employees: Set<EmployeeRange> = emptySet(),
    val sales: Set<SalesRange> = emptySet(),
    /** 평균 연봉, 없으면 추정 연봉과 견줌 */
    val minSalary: Long? = null,
) {
    /** 공고를 회사 값으로 거를 때 사용. 회사 목록은 같은 조건을 색인 질의로 적용 */
    fun matches(company: CompanyBriefView): Boolean {
        val headcount = company.valueOf(CompanyMetricType.EMPLOYEES)
        val revenue = company.valueOf(CompanyMetricType.SALES)
        val salary = company.valueOf(CompanyMetricType.AVERAGE_SALARY) ?: company.valueOf(CompanyMetricType.ESTIMATED_SALARY)
        return (employees.isEmpty() || employees.any { headcount != null && headcount in it.values }) &&
            (sales.isEmpty() || sales.any { revenue != null && revenue in it.values }) &&
            (minSalary == null || (salary ?: 0) >= minSalary)
    }
}
