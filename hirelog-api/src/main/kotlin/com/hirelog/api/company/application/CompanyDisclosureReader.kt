package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyDisclosureView
import com.hirelog.api.company.application.view.CompanyFinanceView
import org.springframework.stereotype.Component
import java.time.LocalDate

/** 전자공시(DART) 사업보고서 원본을 화면에 보여줄 값으로 옮김 */
@Component
class CompanyDisclosureReader(
    private val objectMapper: ObjectMapper,
) {
    companion object {
        private const val CONSOLIDATED = "CFS"
        private const val INCOME_STATEMENT = "IS"
        private const val WON = "KRW"

        /** 당기, 전기, 전전기 */
        private val TERMS = listOf("thstrm", "frmtrm", "bfefrmtrm")
        private val MARKETS = mapOf("Y" to "유가증권", "K" to "코스닥", "N" to "코넥스")

        /** 예: 2025.01.01 ~ 2025.12.31 */
        private val PERIOD_END = Regex("""(\d{4})\.(\d{2})\.(\d{2})\s*$""")
    }

    fun read(company: CompanyRecord): CompanyDisclosureView? {
        val payload = objectMapper.readPayload(company, CompanyDataSource.DART) ?: return null
        val profile = payload.json.path("company")
        val reports =
            payload.json
                .path("reports")
                .fields()
                .asSequence()
                .sortedByDescending { it.key }
                .map { it.value }
                .toList()
        return CompanyDisclosureView(
            corporationName = profile.path("corp_name").textOrNull(),
            market = MARKETS[profile.path("corp_cls").asText()],
            stockCode = profile.path("stock_code").textOrNull(),
            finances =
                reports
                    .flatMap { financesOf(it.path("finances")) }
                    // 나중 보고서가 앞에 있어 고쳐 적은 값이 남음
                    .distinctBy { it.baseDate to it.consolidated }
                    .sortedWith(LATEST_CONSOLIDATED_FIRST),
            staff =
                reports
                    .flatMap { readStaff(it.path("employees").toList()) }
                    .distinctBy { it.baseDate }
                    .sortedByDescending { it.baseDate },
            collectedAt = payload.collectedAt,
        )
    }

    private fun financesOf(rows: JsonNode): List<CompanyFinanceView> =
        rows
            // 원이 아닌 금액을 원으로 보여주지 않음
            .filter { it.path("sj_div").asText() == INCOME_STATEMENT && it.path("currency").asText() == WON }
            .groupBy { it.path("fs_div").asText() == CONSOLIDATED }
            .flatMap { (consolidated, accounts) -> TERMS.flatMap { financesOf(accounts, it, consolidated) } }

    /** 결산월을 바꾼 해는 한 보고서에 결산일이 둘일 수 있어 기간마다 나눔 */
    private fun financesOf(
        accounts: List<JsonNode>,
        term: String,
        consolidated: Boolean,
    ): List<CompanyFinanceView> =
        accounts
            .groupBy { periodEnd(it.path("${term}_dt").asText()) }
            .mapNotNull { (baseDate, rows) -> baseDate?.let { financeOf(rows, term, consolidated, it) } }

    private fun financeOf(
        accounts: List<JsonNode>,
        term: String,
        consolidated: Boolean,
        baseDate: LocalDate,
    ): CompanyFinanceView? {
        // 회사에 따라 «영업이익» 과 «영업이익(손실)» 로 갈림. 금융사는 매출액이 없을 수 있음
        fun amountOf(name: String) =
            accounts.find { it.path("account_nm").asText().startsWith(name) }?.path("${term}_amount")?.amountOrNull()

        return CompanyFinanceView(
            baseDate = baseDate,
            consolidated = consolidated,
            sales = amountOf("매출액"),
            operatingProfit = amountOf("영업이익"),
            netProfit = amountOf("당기순이익"),
        ).takeIf { listOfNotNull(it.sales, it.operatingProfit, it.netProfit).isNotEmpty() }
    }

    private fun periodEnd(period: String): LocalDate? =
        PERIOD_END.find(period)?.destructured?.let { (year, month, day) -> dateOrNull("$year$month$day") }
}
