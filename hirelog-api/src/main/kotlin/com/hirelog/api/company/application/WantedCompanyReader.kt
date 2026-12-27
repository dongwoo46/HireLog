package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyInfoView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** 원티드 회사 페이지 원본을 화면에 보여줄 값으로 옮김 */
@Component
class WantedCompanyReader(
    private val objectMapper: ObjectMapper,
) {
    companion object {
        // 시각이 붙은 값도 오므로 날짜 부분만 사용
        private const val DATE_LENGTH = 10
    }

    fun read(company: CompanyRecord): CompanyInfoView? {
        val payload = objectMapper.readPayload(company, CompanyDataSource.WANTED) ?: return null
        val info = payload.json.path("info")
        val summary = payload.json.path("summary")
        val detail = summary.path("detail")
        return CompanyInfoView(
            name = info.path("name").asText(),
            description = info.path("description").textOrNull(),
            industry = info.path("industryName").textOrNull(),
            foundedYear = info.path("foundedYear").longOrNull()?.toInt(),
            address = info.path("address").path("full_location").textOrNull(),
            homepage = info.path("link").textOrNull(),
            ownerName = detail.path("ownerName").textOrNull(),
            corporationType = detail.path("corpType").textOrNull(),
            tags = info.path("companyTags").mapNotNull { it.path("title").textOrNull() },
            metrics = metricsOf(summary),
            collectedAt = payload.collectedAt,
        )
    }

    private fun metricsOf(summary: JsonNode): List<CompanyMetricView> {
        val employee = summary.path("employee")
        return listOfNotNull(
            metricOf(CompanyMetricType.SALES, summary.path("sales"), "total"),
            metricOf(CompanyMetricType.AVERAGE_SALARY, summary.path("salary"), "salary"),
            metricOf(CompanyMetricType.EMPLOYEES, employee, "total"),
            metricOf(CompanyMetricType.HIRED, employee, "hired"),
            metricOf(CompanyMetricType.LEFT, employee, "left"),
        )
    }

    private fun metricOf(
        type: CompanyMetricType,
        node: JsonNode,
        valueKey: String,
    ): CompanyMetricView? =
        node.path(valueKey).longOrNull()?.let {
            CompanyMetricView(type, it, node.path("source").textOrNull(), dateOf(node.path("updatedAt")))
        }

    private fun dateOf(node: JsonNode): LocalDate? {
        val raw = node.textOrNull() ?: return null
        return try {
            LocalDate.parse(raw.take(DATE_LENGTH))
        } catch (e: DateTimeParseException) {
            log.warn("[COMPANY_BASE_DATE_UNREADABLE] raw={}", raw, e)
            null
        }
    }
}
