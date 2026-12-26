package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyCorporationView
import com.hirelog.api.company.application.view.CompanyFinanceView
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** 금융위 기업기본정보와 재무정보 원본을 화면에 보여줄 값으로 옮김 */
@Component
class CompanyCorporationReader(
    private val objectMapper: ObjectMapper,
) {
    companion object {
        private const val CONSOLIDATED = "110"
        private const val SEPARATE = "120"
        private const val WON = "KRW"
        private val MAX_AMOUNT = Long.MAX_VALUE.toBigDecimal()
    }

    fun read(company: CompanyRecord): CompanyCorporationView? {
        val payload = objectMapper.readPayload(company, CompanyDataSource.FSC) ?: return null
        val corporation = payload.json.path("corporation")
        return CompanyCorporationView(
            corporationName = corporation.path("corpNm").textOrNull(),
            representative = corporation.path("enpRprFnm").textOrNull(),
            market = corporation.path("corpRegMrktDcdNm").textOrNull(),
            foundedOn = corporation.path("enpEstbDt").textOrNull()?.let(::dateOf),
            address = corporation.path("enpBsadr").textOrNull(),
            employees = corporation.path("enpEmpeCnt").amountOrNull()?.takeIf { it > 0 },
            averageSalary = corporation.path("enpPn1AvgSlryAmt").amountOrNull()?.takeIf { it > 0 },
            finances =
                payload.json
                    .path("finances")
                    .mapNotNull(::financeOf)
                    .sortedWith(compareByDescending(CompanyFinanceView::baseDate).thenByDescending { it.consolidated == true }),
            collectedAt = payload.collectedAt,
        )
    }

    private fun financeOf(row: JsonNode): CompanyFinanceView? {
        val baseDate = row.path("basDt").textOrNull()?.let(::dateOf)
        // 원이 아닌 금액을 원으로 보여주지 않음
        if (baseDate == null || row.path("curCd").asText() != WON) return null
        return CompanyFinanceView(
            baseDate = baseDate,
            consolidated =
                when (row.path("fnclDcd").asText()) {
                    CONSOLIDATED -> true
                    SEPARATE -> false
                    else -> null
                },
            sales = row.path("enpSaleAmt").amountOrNull(),
            operatingProfit = row.path("enpBzopPft").amountOrNull(),
            netProfit = row.path("enpCrtmNpf").amountOrNull(),
        )
    }

    /** 금액과 인원이 글자로 옴. 소수 아래는 버리고, 읽지 못하면 비우고 기록 */
    private fun JsonNode.amountOrNull(): Long? {
        val raw = textOrNull() ?: return null
        val amount = raw.replace(",", "").toBigDecimalOrNull()?.takeIf { it.abs() <= MAX_AMOUNT }
        if (amount == null) log.warn("[COMPANY_AMOUNT_UNREADABLE] raw={}", raw)
        return amount?.toLong()
    }

    private fun dateOf(raw: String): LocalDate? =
        try {
            LocalDate.parse(raw, DateTimeFormatter.BASIC_ISO_DATE)
        } catch (e: DateTimeParseException) {
            log.warn("[COMPANY_CORPORATION_DATE_UNREADABLE] raw={}", raw, e)
            null
        }
}
