package com.hirelog.api.company.application.view

import java.time.LocalDate

/** 공고 상세에 함께 보여줄 회사 정보. 모으지 못한 값은 null */
data class CompanyInfoView(
    val name: String,
    val description: String?,
    val industry: String?,
    val foundedYear: Int?,
    val address: String?,
    val homepage: String?,
    val ownerName: String?,
    val corporationType: String?,
    val tags: List<String>,
    val metrics: List<CompanyMetricView>,
    val collectedAt: LocalDate
)

/** 같은 항목도 출처와 기준일에 따라 값이 달라 함께 보여줌 */
data class CompanyMetricView(
    val type: CompanyMetricType,
    val value: Long,
    val source: String?,
    val baseDate: LocalDate?
)

enum class CompanyMetricType {
    /** 매출액(원) */
    SALES,

    /** 평균 연봉(원) */
    AVERAGE_SALARY,

    /** 사원 수(명) */
    EMPLOYEES,

    /** 최근 1년 입사자(명) */
    HIRED,

    /** 최근 1년 퇴사자(명) */
    LEFT
}
