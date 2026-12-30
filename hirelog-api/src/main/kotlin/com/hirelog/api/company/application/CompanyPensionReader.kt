package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyPensionMonthView
import com.hirelog.api.company.application.view.CompanyPensionView
import com.hirelog.api.company.application.view.CompanySalaryEstimateView
import org.springframework.stereotype.Component
import java.math.BigDecimal
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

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
                    .mapNotNull { monthViewOf(it.key, it.value) },
            collectedAt = payload.collectedAt,
        )
    }

    /** 국민연금에서 확인했거나 회원이 고른 사업장의 이름. 서비스 이름과 다른 법인명으로도 찾게 함 */
    fun workplaceNames(company: CompanyRecord): List<String> =
        listOfNotNull(
            pension(company)?.workplaceName,
            objectMapper
                .readPayload(company, CompanyDataSource.CHOSEN)
                ?.json
                ?.path("name")
                ?.textOrNull(),
        )

    fun estimate(company: CompanyRecord): CompanySalaryEstimateView? {
        val json = objectMapper.readPayload(company, CompanyDataSource.ESTIMATE)?.json
        val month = json?.path("month")?.asText()?.let(::monthOf)
        if (json == null || month == null) return null
        val percent = BigDecimal.valueOf(json.path("rate_permille").asLong(), 1)
        return CompanySalaryEstimateView(
            salary = json.path("salary").asLong(),
            month = month,
            employees = json.path("employees").asInt(),
            amount = json.path("amount").asLong(),
            ratePercent = percent.stripTrailingZeros().toPlainString(),
        )
    }

    private fun monthViewOf(
        month: String,
        value: JsonNode,
    ): CompanyPensionMonthView? =
        monthOf(month)?.let {
            CompanyPensionMonthView(
                month = it,
                employees = value.path("employees").asInt(),
                hired = value.path("hired").asInt(),
                left = value.path("left").asInt(),
            )
        }

    /** 한 회사의 값이 깨져도 목록 전체가 실패하지 않게 그 값만 비움 */
    private fun monthOf(key: String): String? =
        try {
            YearMonth.parse(key, MONTH_KEY).toString()
        } catch (e: DateTimeParseException) {
            log.warn("[COMPANY_MONTH_UNREADABLE] raw={}", key, e)
            null
        }
}
