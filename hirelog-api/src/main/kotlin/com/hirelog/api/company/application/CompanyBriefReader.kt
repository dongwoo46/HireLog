package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import com.hirelog.api.company.application.view.EmployeeGrowthView
import org.springframework.stereotype.Component
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** 저장한 원본에서 공고 카드에 보일 값만 옮김 */
@Component
class CompanyBriefReader(
    private val wantedReader: WantedCompanyReader,
    private val pensionReader: CompanyPensionReader,
    private val corporationReader: CompanyCorporationReader,
    private val disclosureReader: CompanyDisclosureReader,
    private val summaryReader: CompanySummaryReader,
) {
    companion object {
        private const val MAX_INTRO_LENGTH = 200
        private const val MAX_GROWTH_MONTHS = 12L
        private const val PERCENT = 100.0

        // 국민연금은 최근 12달을 주므로 처음 모은 회사는 11달 차이까지만 있음
        private const val MIN_GROWTH_MONTHS = 11L
        private val SENTENCE_END = Regex("(?<=[.!?])\\s+|\\n")
    }

    fun read(company: CompanyRecord): CompanyBriefView {
        val wanted = wantedReader.read(company)
        val metrics = summaryReader.read(company)
        return CompanyBriefView(
            id = company.id,
            name = company.name,
            intro = wanted?.description?.let(::firstSentence),
            domain = CompanyDomainClassifier.classify(wanted?.tags.orEmpty(), wanted?.description),
            metrics = metrics,
            salesGrowthPercent = salesGrowth(company, metrics),
            employeeGrowth = employeeGrowth(company),
            industry = wanted?.industry,
        )
    }

    private fun firstSentence(text: String): String? =
        text
            .split(SENTENCE_END)
            .map(String::trim)
            .firstOrNull(String::isNotEmpty)
            ?.take(MAX_INTRO_LENGTH)

    /** 카드에 보이는 매출과 같은 출처로 계산. 연결과 별도를 섞어 비교하지 않음 */
    private fun salesGrowth(
        company: CompanyRecord,
        metrics: List<CompanyMetricView>,
    ): Int? {
        val finances =
            when (metrics.find { it.type == CompanyMetricType.SALES }?.source) {
                CompanyDataSource.DART.name -> disclosureReader.read(company)?.finances

                CompanyDataSource.FSC.name -> corporationReader.read(company)?.finances

                // 원티드는 한 해 값만 있음
                else -> null
            }.orEmpty().filter { (it.sales ?: 0) > 0 }
        val latest = finances.maxByOrNull { it.baseDate } ?: return null
        val before = finances.find { it.consolidated == latest.consolidated && it.baseDate == latest.baseDate.minusYears(1) }
        return before?.let { percentOf(it.sales, latest.sales) }
    }

    private fun employeeGrowth(company: CompanyRecord): EmployeeGrowthView? {
        val months =
            pensionReader
                .pension(company)
                ?.months
                .orEmpty()
                .filter { it.employees > 0 }
        val latest = months.maxByOrNull { it.month } ?: return null
        val gaps = months.associateBy { ChronoUnit.MONTHS.between(YearMonth.parse(it.month), YearMonth.parse(latest.month)) }
        val gap = (MAX_GROWTH_MONTHS downTo MIN_GROWTH_MONTHS).firstOrNull { it in gaps }
        val percent = percentOf(gaps[gap]?.employees?.toLong(), latest.employees.toLong())
        return if (gap == null || percent == null) null else EmployeeGrowthView(percent, gap.toInt())
    }

    private fun percentOf(
        before: Long?,
        after: Long?,
    ): Int? = if (before == null || after == null) null else ((after - before) * PERCENT / before).roundToInt()
}
