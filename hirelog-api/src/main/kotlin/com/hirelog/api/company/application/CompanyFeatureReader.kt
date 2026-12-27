package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanyFeatureView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyNoMatchReason
import org.springframework.stereotype.Component
import java.time.LocalDate
import kotlin.math.roundToInt

/** 카드의 회사 값에 추천에만 쓰는 값을 더함 */
@Component
class CompanyFeatureReader(
    private val wantedReader: WantedCompanyReader,
    private val pensionReader: CompanyPensionReader,
    private val corporationReader: CompanyCorporationReader,
    private val disclosureReader: CompanyDisclosureReader,
    private val ventureReader: CompanyVentureReader,
) {
    companion object {
        private const val YEAR_MONTHS = 12
        private const val PERCENT = 100.0
    }

    fun read(
        company: CompanyRecord,
        brief: CompanyBriefView,
    ): CompanyFeatureView {
        val disclosure = disclosureReader.read(company)
        val hasNoReport = company.isUnmatched(CompanyDataSource.DART, CompanyNoMatchReason.NO_REPORT)
        return CompanyFeatureView(
            companyId = company.id,
            domain = brief.domain,
            employees = brief.valueOf(CompanyMetricType.EMPLOYEES),
            sales = brief.valueOf(CompanyMetricType.SALES),
            operatingProfit = brief.valueOf(CompanyMetricType.OPERATING_PROFIT),
            averageSalary = brief.valueOf(CompanyMetricType.AVERAGE_SALARY),
            estimatedSalary = pensionReader.estimate(company)?.salary,
            salesGrowthPercent = brief.salesGrowthPercent,
            employeeGrowthPercent = brief.employeeGrowth?.percent,
            foundedYear = corporationReader.read(company)?.foundedOn?.year ?: wantedReader.read(company)?.foundedYear,
            leaverPercent = pensionLeavers(company) ?: wantedLeavers(company),
            isListed = disclosure?.let { it.market != null } ?: falseIf(hasNoReport),
            isDisclosed = disclosure?.let { true } ?: falseIf(hasNoReport),
            isVenture = isVenture(company),
        )
    }

    private fun pensionLeavers(company: CompanyRecord): Int? {
        val months =
            pensionReader
                .pension(company)
                ?.months
                .orEmpty()
                .take(YEAR_MONTHS)
        if (months.size < YEAR_MONTHS) return null
        return percentOf(months.sumOf { it.left }.toLong(), months.first().employees.toLong())
    }

    private fun wantedLeavers(company: CompanyRecord): Int? {
        val metrics = wantedReader.read(company)?.metrics.orEmpty()

        fun valueOf(type: CompanyMetricType) = metrics.find { it.type == type }?.value
        return percentOf(valueOf(CompanyMetricType.LEFT), valueOf(CompanyMetricType.EMPLOYEES))
    }

    /** 유효기간이 지났으면 false */
    private fun isVenture(company: CompanyRecord): Boolean? {
        val venture =
            ventureReader.read(company)
                ?: return falseIf(company.isUnmatched(CompanyDataSource.VENTURE, CompanyNoMatchReason.NOT_LISTED))
        val today = LocalDate.now()
        val endDates = venture.certificates.map { it.endsOn }
        return when {
            endDates.any { it?.isBefore(today) == false } -> true

            // 끝나는 날을 못 읽은 확인서가 있으면 만료됐다고 말할 수 없음
            endDates.isEmpty() || null in endDates -> null

            else -> false
        }
    }

    private fun CompanyRecord.isUnmatched(
        source: CompanyDataSource,
        reason: CompanyNoMatchReason,
    ): Boolean = source(source)?.let { it.payload == null && it.reason == reason.name } == true

    // 조회가 안 끝났거나 회사를 확인하지 못했으면 «아님» 이 아니라 모름
    private fun falseIf(isConfirmed: Boolean): Boolean? = if (isConfirmed) false else null

    private fun percentOf(
        part: Long?,
        whole: Long?,
    ): Int? = if (part == null || whole == null || whole <= 0) null else (part * PERCENT / whole).roundToInt()
}
