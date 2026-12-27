package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyFinanceView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import com.hirelog.api.company.application.view.CompanyStaffView
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.YearMonth

/** 목록과 공고에 쓰는 대표값. 항목마다 한 출처만 고르고 기준은 설계 문서 company-info.md 4절 */
@Component
class CompanySummaryReader(
    private val wantedReader: WantedCompanyReader,
    private val pensionReader: CompanyPensionReader,
    private val corporationReader: CompanyCorporationReader,
    private val disclosureReader: CompanyDisclosureReader,
) {
    fun read(company: CompanyRecord): List<CompanyMetricView> {
        val wanted = wantedReader.read(company)?.metrics.orEmpty()
        val disclosure = disclosureReader.read(company)
        // 앞에 둔 출처가 기준일이 같을 때 이김
        val finances =
            financeMetrics(disclosure?.finances, CompanyDataSource.DART) +
                financeMetrics(corporationReader.read(company)?.finances, CompanyDataSource.FSC) + wanted
        return listOfNotNull(
            latest(finances, CompanyMetricType.SALES),
            latest(finances, CompanyMetricType.OPERATING_PROFIT),
            latestEmployees(company) ?: wanted.find { it.type == CompanyMetricType.EMPLOYEES },
            disclosure?.staff?.firstOrNull()?.let(::disclosedSalary)
                ?: wanted.find { it.type == CompanyMetricType.AVERAGE_SALARY }
                ?: estimatedSalary(company),
        )
    }

    /** 목록에는 원티드 연봉이 있어도 추정 연봉을 함께 둠 */
    fun readForList(company: CompanyRecord): List<CompanyMetricView> =
        (read(company) + listOfNotNull(estimatedSalary(company))).distinctBy { it.type }

    /** 오래된 정부 값이 최근 값을 가리지 않게 기준일이 가장 나중인 것 */
    private fun latest(
        metrics: List<CompanyMetricView>,
        type: CompanyMetricType,
    ): CompanyMetricView? = metrics.filter { it.type == type }.maxByOrNull { it.baseDate ?: LocalDate.MIN }

    private fun financeMetrics(
        finances: List<CompanyFinanceView>?,
        source: CompanyDataSource,
    ): List<CompanyMetricView> =
        finances.orEmpty().flatMap { finance ->
            listOf(
                CompanyMetricType.SALES to finance.sales,
                CompanyMetricType.OPERATING_PROFIT to finance.operatingProfit,
            ).mapNotNull { (type, value) ->
                // 0 은 실제 0원인지 모르는 값인지 가를 수 없어 다른 출처의 값을 가리지 않게 함
                value?.takeIf { it != 0L }?.let {
                    CompanyMetricView(type, it, source.name, finance.baseDate)
                }
            }
        }

    private fun disclosedSalary(staff: CompanyStaffView): CompanyMetricView? =
        staff.averageSalary?.let {
            CompanyMetricView(CompanyMetricType.AVERAGE_SALARY, it, CompanyDataSource.DART.name, staff.baseDate)
        }

    private fun latestEmployees(company: CompanyRecord): CompanyMetricView? =
        pensionReader.pension(company)?.months?.firstOrNull()?.let {
            pensionMetric(CompanyMetricType.EMPLOYEES, it.employees.toLong(), it.month)
        }

    private fun estimatedSalary(company: CompanyRecord): CompanyMetricView? =
        pensionReader.estimate(company)?.let {
            pensionMetric(CompanyMetricType.ESTIMATED_SALARY, it.salary, it.month)
        }

    private fun pensionMetric(
        type: CompanyMetricType,
        value: Long,
        month: String,
    ) = CompanyMetricView(type, value, CompanyDataSource.NPS.name, YearMonth.parse(month).atEndOfMonth())
}
