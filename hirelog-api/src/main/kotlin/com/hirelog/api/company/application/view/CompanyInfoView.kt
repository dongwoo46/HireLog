package com.hirelog.api.company.application.view

import java.time.LocalDate

/** 원티드에서 모은 회사 정보. 모으지 못한 값은 null */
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
    val collectedAt: LocalDate,
    /** 회사 상세 화면의 번호 */
    val companyId: Long? = null,
    /** 항목마다 여러 출처 중 하나만 고른 대표값 */
    val summary: List<CompanyMetricView> = emptyList(),
)

/** 같은 항목도 출처와 기준일에 따라 값이 달라 함께 보여줌 */
data class CompanyMetricView(
    val type: CompanyMetricType,
    val value: Long,
    val source: String?,
    val baseDate: LocalDate?,
)

enum class CompanyMetricType {
    /** 매출액(원) */
    SALES,

    /** 영업이익(원). 적자면 음수 */
    OPERATING_PROFIT,

    /** 평균 연봉(원) */
    AVERAGE_SALARY,

    /** 국민연금 고지금액으로 계산한 추정 연봉(원) */
    ESTIMATED_SALARY,

    /** 사원 수(명) */
    EMPLOYEES,

    /** 최근 1년 입사자(명) */
    HIRED,

    /** 최근 1년 퇴사자(명) */
    LEFT,
}
