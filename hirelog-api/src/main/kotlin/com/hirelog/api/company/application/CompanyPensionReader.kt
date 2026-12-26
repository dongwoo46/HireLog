package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyPensionMonthView
import com.hirelog.api.company.application.view.CompanyPensionView
import com.hirelog.api.company.application.view.CompanySalaryEstimateView
import org.springframework.stereotype.Component
import java.math.BigDecimal
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** 국민연금 가입 사업장과 그 값으로 계산한 추정 연봉을 화면에 보여줄 값으로 옮김 */
@Component
class CompanyPensionReader(
    private val objectMapper: ObjectMapper,
) {
    companion object {
        // 수집기가 저장한 달의 꼴. 예: 202611
        private val MONTH_KEY = DateTimeFormatter.ofPattern("yyyyMM")
    }

    fun pension(company: CompanyRecord): CompanyPensionView? {
        val payload = objectMapper.readPayload(company, CompanyDataSource.NPS) ?: return null
        val workplace = payload.json.path("workplace")
        return CompanyPensionView(
            workplaceName = workplace.path("name").textOrNull(),
            address = workplace.path("address").textOrNull(),
            industry = workplace.path("industry").textOrNull(),
            evidence =
                payload.json
                    .path("match")
                    .path("evidence")
                    .mapNotNull { it.textOrNull() },
            months =
                payload.json
                    .path("months")
                    .properties()
                    .sortedByDescending { it.key }
                    .map { monthViewOf(it.key, it.value) },
            collectedAt = payload.collectedAt,
        )
    }

    fun estimate(company: CompanyRecord): CompanySalaryEstimateView? {
        val json = objectMapper.readPayload(company, CompanyDataSource.ESTIMATE)?.json ?: return null
        val percent = BigDecimal.valueOf(json.path("rate_permille").asLong(), 1)
        return CompanySalaryEstimateView(
            salary = json.path("salary").asLong(),
            month = monthOf(json.path("month").asText()),
            employees = json.path("employees").asInt(),
            amount = json.path("amount").asLong(),
            ratePercent = percent.stripTrailingZeros().toPlainString(),
        )
    }

    private fun monthViewOf(
        month: String,
        value: JsonNode,
    ) = CompanyPensionMonthView(
        month = monthOf(month),
        employees = value.path("employees").asInt(),
        hired = value.path("hired").asInt(),
        left = value.path("left").asInt(),
    )

    private fun monthOf(key: String): String = YearMonth.parse(key, MONTH_KEY).toString()
}
