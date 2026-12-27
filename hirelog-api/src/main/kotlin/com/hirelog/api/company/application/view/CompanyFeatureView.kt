package com.hirelog.api.company.application.view

import com.fasterxml.jackson.annotation.JsonProperty
import com.hirelog.api.job.domain.type.CompanyDomain

/** 추천 점수의 재료가 되는 회사 값. 카드와 같은 대표값이고, 모르면 null */
data class CompanyFeatureView(
    val companyId: Long,
    val domain: CompanyDomain? = null,
    val employees: Long? = null,
    val sales: Long? = null,
    val operatingProfit: Long? = null,
    /** 전자공시나 원티드의 실제 평균 연봉(원) */
    val averageSalary: Long? = null,
    /** 국민연금으로 추정한 연봉(원). 월 소득 상한 때문에 높은 연봉은 낮게 나옴 */
    val estimatedSalary: Long? = null,
    val salesGrowthPercent: Int? = null,
    val employeeGrowthPercent: Int? = null,
    val foundedYear: Int? = null,
    /** 최근 1년 퇴사자가 지금 인원의 몇 %인지 */
    val leaverPercent: Int? = null,
    // JSON 이름에서 is 가 빠지지 않게 고정
    @get:JsonProperty("isListed")
    val isListed: Boolean? = null,
    /** 전자공시에 사업보고서를 내는지 */
    @get:JsonProperty("isDisclosed")
    val isDisclosed: Boolean? = null,
    @get:JsonProperty("isVenture")
    val isVenture: Boolean? = null,
)
