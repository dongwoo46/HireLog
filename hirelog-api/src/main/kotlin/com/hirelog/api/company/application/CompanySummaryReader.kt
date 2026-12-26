package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import org.springframework.stereotype.Component
import java.time.YearMonth

/** 목록과 공고에 쓰는 대표값. 항목마다 한 출처만 고르고 순서는 설계 문서 company-info.md 4절 */
@Component
class CompanySummaryReader(
    private val wantedReader: WantedCompanyReader,
    private val pensionReader: CompanyPensionReader,
) {
    companion object {
        private const val PENSION_SOURCE = "NPS"
    }

    fun read(company: CompanyRecord): List<CompanyMetricView> {
        val wanted =
            wantedReader
                .read(company)
                ?.metrics
                .orEmpty()
                .associateBy { it.type }
        return listOfNotNull(
            wanted[CompanyMetricType.SALES],
            latestEmployees(company) ?: wanted[CompanyMetricType.EMPLOYEES],
            wanted[CompanyMetricType.AVERAGE_SALARY] ?: estimatedSalary(company),
        )
    }

    /** 목록에는 원티드 연봉이 있어도 추정 연봉을 함께 둠 */
    fun readForList(company: CompanyRecord): List<CompanyMetricView> =
        (read(company) + listOfNotNull(estimatedSalary(company))).distinctBy { it.type }

    private fun latestEmployees(company: CompanyRecord): CompanyMetricView? =
        pensionReader.pension(company)?.months?.firstOrNull()?.let {
            metricOf(CompanyMetricType.EMPLOYEES, it.employees.toLong(), it.month)
        }

    private fun estimatedSalary(company: CompanyRecord): CompanyMetricView? =
        pensionReader.estimate(company)?.let {
            metricOf(CompanyMetricType.ESTIMATED_SALARY, it.salary, it.month)
        }

    private fun metricOf(
        type: CompanyMetricType,
        value: Long,
        month: String,
    ) = CompanyMetricView(type, value, PENSION_SOURCE, YearMonth.parse(month).atEndOfMonth())
}
