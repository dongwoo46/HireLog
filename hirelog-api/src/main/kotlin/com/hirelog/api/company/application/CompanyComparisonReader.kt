package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyNoMatchReason
import com.hirelog.api.company.application.view.CompanyProfileDetailView
import com.hirelog.api.company.application.view.CompanySourceStatus
import com.hirelog.api.company.application.view.CompanySourceView
import com.hirelog.api.company.application.view.CompanyVentureView
import com.hirelog.api.company.application.view.ComparedCompanyView
import com.hirelog.api.company.application.view.TurnoverView
import com.hirelog.api.company.application.view.VentureMark
import org.springframework.stereotype.Component
import java.time.LocalDate

/** 비교표에 보일 회사 값. 카드와 같은 대표값을 쓰고 상세에만 있는 값을 더함 */
@Component
class CompanyComparisonReader(
    private val briefReader: CompanyBriefReader,
    private val summaryReader: CompanySummaryReader,
    private val detailReader: CompanyDetailReader,
) {
    companion object {
        private const val TURNOVER_MONTHS = 12
    }

    fun read(company: CompanyRecord): ComparedCompanyView {
        val brief = briefReader.read(company)
        val detail = detailReader.read(company)
        return ComparedCompanyView(
            id = company.id,
            name = company.name,
            // 추정 연봉을 평균 연봉과 따로 둠
            metrics = summaryReader.readForList(company),
            salesGrowthPercent = brief.salesGrowthPercent,
            employeeGrowth = brief.employeeGrowth,
            turnover = turnoverOf(detail),
            domain = brief.domain,
            foundedYear =
                detail.wanted?.foundedYear ?: detail.corporation.data
                    ?.foundedOn
                    ?.year,
            // 국민연금에서 고른 회사는 원티드 주소가 없음
            address = detail.wanted?.address ?: detail.pension.data?.address,
            venture = ventureOf(detail.venture),
        )
    }

    /** 달마다의 국민연금 값이 있으면 더하고, 없으면 원티드의 최근 1년 값 */
    private fun turnoverOf(detail: CompanyProfileDetailView): TurnoverView? {
        val months =
            detail.pension.data
                ?.months
                .orEmpty()
                .take(TURNOVER_MONTHS)
        if (months.isNotEmpty()) {
            return TurnoverView(months.sumOf { it.hired.toLong() }, months.sumOf { it.left.toLong() }, months.size)
        }
        val metrics = detail.wanted?.metrics.orEmpty()
        val hired = metrics.find { it.type == CompanyMetricType.HIRED }?.value
        val left = metrics.find { it.type == CompanyMetricType.LEFT }?.value
        return if (hired == null || left == null) null else TurnoverView(hired, left, TURNOVER_MONTHS)
    }

    private fun ventureOf(view: CompanySourceView<CompanyVentureView>): VentureMark? {
        val certificates = view.data?.certificates
        if (view.status == CompanySourceStatus.FETCHED && certificates != null) {
            val today = LocalDate.now()
            val valid = certificates.any { certificate -> certificate.endsOn?.let { !it.isBefore(today) } == true }
            return if (valid) VentureMark.CERTIFIED else VentureMark.EXPIRED
        }
        return VentureMark.NOT_LISTED.takeIf { view.reason == CompanyNoMatchReason.NOT_LISTED }
    }
}
