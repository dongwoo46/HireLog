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
        private const val WON = "KRW"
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
                    .sortedWith(compareByDescending(CompanyFinanceView::baseDate).thenByDescending { it.consolidated }),
            collectedAt = payload.collectedAt,
        )
    }

    private fun financeOf(row: JsonNode): CompanyFinanceView? {
        val baseDate = row.path("basDt").textOrNull()?.let(::dateOf)
        // 원이 아닌 금액을 원으로 보여주지 않음
        if (baseDate == null || row.path("curCd").asText() != WON) return null
        return CompanyFinanceView(
            baseDate = baseDate,
            consolidated = row.path("fnclDcd").asText() == CONSOLIDATED,
            sales = row.path("enpSaleAmt").amountOrNull(),
            operatingProfit = row.path("enpBzopPft").amountOrNull(),
            netProfit = row.path("enpCrtmNpf").amountOrNull(),
        )
    }

    /** 금액과 인원이 글자로 옴 */
    private fun JsonNode.amountOrNull(): Long? = textOrNull()?.toLongOrNull()

    private fun dateOf(raw: String): LocalDate? =
        try {
            LocalDate.parse(raw, DateTimeFormatter.BASIC_ISO_DATE)
        } catch (e: DateTimeParseException) {
            log.warn("[COMPANY_CORPORATION_DATE_UNREADABLE] raw={}", raw, e)
            null
        }
}
