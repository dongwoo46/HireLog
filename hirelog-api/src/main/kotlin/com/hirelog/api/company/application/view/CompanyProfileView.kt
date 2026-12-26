package com.hirelog.api.company.application.view

import java.time.LocalDate

/** 회사 목록의 한 줄 */
data class CompanyProfileListView(
    val id: Long,
    val name: String,
    val industry: String?,
    val summary: List<CompanyMetricView>,
)

/** 회사 상세. 값을 합치지 않고 출처마다 따로 둠 */
data class CompanyProfileDetailView(
    val id: Long,
    val name: String,
    val wanted: CompanyInfoView?,
    val pension: CompanyPensionView?,
    val pensionStatus: CompanySourceStatus,
    /** 확인하지 못한 이유. 수집기의 NO_MATCH 이유 값 */
    val pensionReason: CompanyNoMatchReason?,
    val estimate: CompanySalaryEstimateView?,
)

enum class CompanySourceStatus {
    /** 아직 읽지 않음 */
    PENDING,

    /** 읽지 못해 다시 시도할 예정 */
    FAILED,
    FETCHED,

    /** 같은 회사인지 확인하지 못함 */
    NO_MATCH,
}

/** 수집기 nps_lookup.py 의 이유 값과 같음 */
enum class CompanyNoMatchReason { NAME_NOT_FOUND, NO_EVIDENCE, SEVERAL_MATCHED, TOO_MANY_WORKPLACES }

/** 국민연금 가입 사업장 */
data class CompanyPensionView(
    val workplaceName: String?,
    val address: String?,
    val industry: String?,
    /** 같은 회사로 본 근거. ADDRESS, EMPLOYEES */
    val evidence: List<String>,
    /** 최근 달부터 */
    val months: List<CompanyPensionMonthView>,
    val collectedAt: LocalDate,
)

data class CompanyPensionMonthView(
    /** 예: 2026-11 */
    val month: String,
    val employees: Int,
    val hired: Int,
    val left: Int,
)

/** 고지금액 ÷ 가입자 수 ÷ 보험료율 × 12 */
data class CompanySalaryEstimateView(
    val salary: Long,
    val month: String,
    val employees: Int,
    val amount: Long,
    val ratePercent: String,
)
