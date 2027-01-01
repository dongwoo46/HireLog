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
    val wantedStatus: CompanySourceStatus,
    val pension: CompanySourceView<CompanyPensionView>,
    val corporation: CompanySourceView<CompanyCorporationView>,
    val disclosure: CompanySourceView<CompanyDisclosureView>,
    val venture: CompanySourceView<CompanyVentureView>,
    val estimate: CompanySalaryEstimateView?,
)

/** 정부 출처 하나. data 가 없으면 status 와 reason 이 까닭 */
data class CompanySourceView<T>(
    val status: CompanySourceStatus,
    /** NO_MATCH 일 때만 */
    val reason: CompanyNoMatchReason?,
    val data: T?,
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

/** 수집기 nps_lookup.py, fsc_lookup.py, dart_lookup.py, venture_lookup.py 의 이유 값과 같음 */
enum class CompanyNoMatchReason {
    NAME_NOT_FOUND,
    NO_EVIDENCE,
    SEVERAL_MATCHED,
    TOO_MANY_WORKPLACES,
    TOO_MANY_CORPORATIONS,

    /** 최근 3년 사업보고서가 없음. 공시 의무가 없는 회사 대부분 */
    NO_REPORT,

    /** 금융위 자료에 DART 번호가 없음 */
    NO_DART_NUMBER,

    /** 벤처기업명단에 이름이 같은 회사가 없음. 벤처 확인을 받지 않은 회사 대부분 */
    NOT_LISTED,

    /** 대조할 값을 주는 앞 출처에서 확인하지 못해 찾지 않음. 수집기는 저장하지 않고 조회할 때 붙임 */
    BASIS_NOT_MATCHED,
}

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

/** 금융위에 등록된 법인. 0 으로 오는 모르는 값은 null */
data class CompanyCorporationView(
    val corporationName: String?,
    val representative: String?,
    val market: String?,
    val foundedOn: LocalDate?,
    val address: String?,
    val employees: Long?,
    val averageSalary: Long?,
    /** 최근 연도부터. 같은 해에 연결과 별도가 함께 있을 수 있음 */
    val finances: List<CompanyFinanceView>,
    val collectedAt: LocalDate,
)

/** 한 해의 재무(원) */
data class CompanyFinanceView(
    val baseDate: LocalDate,
    /** 연결이면 true, 별도면 false, 모르는 구분이면 null */
    val consolidated: Boolean?,
    val sales: Long?,
    val operatingProfit: Long?,
    val netProfit: Long?,
)

/** 전자공시(DART) 사업보고서 */
data class CompanyDisclosureView(
    val corporationName: String?,
    /** 상장하지 않은 회사면 null */
    val market: String?,
    val stockCode: String?,
    /** 최근 결산부터. 같은 해에 연결과 별도가 함께 있을 수 있음 */
    val finances: List<CompanyFinanceView>,
    /** 최근 결산부터 */
    val staff: List<CompanyStaffView>,
    val collectedAt: LocalDate,
)

data class CompanyStaffView(
    val baseDate: LocalDate,
    val employees: Long,
    /** 1인 평균 급여(원). 표가 일부 비었으면 null */
    val averageSalary: Long?,
)

/** 중소벤처기업부 벤처기업명단 */
data class CompanyVentureView(
    val companyName: String?,
    /** 시군구까지만 있음 */
    val address: String?,
    /** 같은 회사로 본 근거. DISTRICT, REPRESENTATIVE */
    val evidence: List<String>,
    /** 나중에 받은 것부터 */
    val certificates: List<CompanyVentureCertificateView>,
    /** 이 회사를 찾은 명단의 기준일. 명단은 1년에 한 번 갱신 */
    val listedOn: LocalDate?,
    val collectedAt: LocalDate,
)

data class CompanyVentureCertificateView(
    /** 예: 벤처투자유형 */
    val type: String?,
    val startsOn: LocalDate?,
    val endsOn: LocalDate?,
    val industry: String?,
    val product: String?,
)
