package com.hirelog.api.company.application

import com.hirelog.api.company.application.view.CompanyBriefView

/** 회사 목록 거르기. 이름 검색과 달리 해석한 회사 값이 있어야 판단 가능 */
data class CompanyListFilter(
    val metrics: CompanyMetricCondition = CompanyMetricCondition(),
    /** 원티드 업종 그대로. 이름에 쉼표가 들어 하나만 받음 */
    val industry: String? = null,
) {
    fun matches(company: CompanyBriefView): Boolean = (industry == null || company.industry == industry) && metrics.matches(company)
}
