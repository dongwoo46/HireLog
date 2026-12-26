package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRawData
import com.hirelog.api.company.application.view.CompanyInfoView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * 수집한 회사 원본을 화면에 보여줄 값으로 옮기는 조회 서비스
 *
 * 비어 있거나 읽지 못한 값은 null. 다른 값으로 채우지 않음
 */
@Service
@Transactional(readOnly = true)
class CompanyInfoReadService(
    private val query: CompanyInfoQuery,
    private val objectMapper: ObjectMapper
) {

    fun findByPostingUrl(postingUrl: String): CompanyInfoView? =
        query.findWantedByPostingUrl(postingUrl)?.let(::toView)

    private fun toView(raw: CompanyRawData): CompanyInfoView {
        val payload = objectMapper.readTree(raw.payload)
        val info = payload.path("info")
        val summary = payload.path("summary")
        val detail = summary.path("detail")
        return CompanyInfoView(
            name = info.path("name").asText(),
            description = textOf(info.path("description")),
            industry = textOf(info.path("industryName")),
            foundedYear = longOf(info.path("foundedYear"))?.toInt(),
            address = textOf(info.path("address").path("full_location")),
            homepage = textOf(info.path("link")),
            ownerName = textOf(detail.path("ownerName")),
            corporationType = textOf(detail.path("corpType")),
            tags = info.path("companyTags").mapNotNull { textOf(it.path("title")) },
            metrics = metricsOf(summary),
            collectedAt = raw.fetchedAt.toLocalDate()
        )
    }

    private fun metricsOf(summary: JsonNode): List<CompanyMetricView> {
        val employee = summary.path("employee")
        return listOfNotNull(
            metricOf(CompanyMetricType.SALES, summary.path("sales"), "total"),
            metricOf(CompanyMetricType.AVERAGE_SALARY, summary.path("salary"), "salary"),
            metricOf(CompanyMetricType.EMPLOYEES, employee, "total"),
            metricOf(CompanyMetricType.HIRED, employee, "hired"),
            metricOf(CompanyMetricType.LEFT, employee, "left")
        )
    }

    private fun metricOf(type: CompanyMetricType, node: JsonNode, valueKey: String): CompanyMetricView? {
        val value = longOf(node.path(valueKey)) ?: return null
        return CompanyMetricView(type, value, textOf(node.path("source")), dateOf(node.path("updatedAt")))
    }

    private fun textOf(node: JsonNode): String? = node.takeIf { it.isTextual }?.asText()?.trim()?.ifEmpty { null }

    private fun longOf(node: JsonNode): Long? = node.takeIf { it.isNumber }?.asLong()

    // 시각이 붙은 값도 오므로 날짜 10자만 사용
    private fun dateOf(node: JsonNode): LocalDate? {
        val raw = textOf(node) ?: return null
        return try {
            LocalDate.parse(raw.take(10))
        } catch (e: DateTimeParseException) {
            log.warn("[COMPANY_BASE_DATE_UNREADABLE] raw={}", raw, e)
            null
        }
    }
}
