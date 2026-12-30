package com.hirelog.api.company.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.port.CompanySourceRecord
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.EmployeeGrowthView
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("공고 카드의 회사 값 테스트")
class CompanyBriefReaderTest {
    private val mapper = jacksonObjectMapper()
    private val wanted = WantedCompanyReader(mapper)
    private val pension = CompanyPensionReader(mapper)
    private val corporation = CompanyCorporationReader(mapper)
    private val disclosure = CompanyDisclosureReader(mapper)
    private val summary = CompanySummaryReader(wanted, pension, corporation, disclosure)
    private val reader = CompanyBriefReader(wanted, pension, corporation, disclosure, summary)

    private fun read(vararg payloads: Pair<String, String>): CompanyBriefView =
        reader.read(
            CompanyRecord(
                1,
                "예시회사",
                payloads.map { CompanySourceRecord(it.first, "FETCHED", it.second, null, LocalDateTime.now()) },
                "WANTED",
            ),
        )

    private fun finance(
        year: Int,
        sales: Long,
        kind: String = "120",
    ) = """{"basDt": "${year}1231", "curCd": "KRW", "fnclDcd": "$kind", "enpSaleAmt": "$sales"}"""

    private fun corporationOf(vararg finances: String) = "FSC" to """{"corporation": {}, "finances": [${finances.joinToString()}]}"""

    private fun disclosureOf(
        year: Int,
        sales: Long,
        before: Long,
    ) = "DART" to
        """{"company": {}, "reports": {"$year": {"finances": [{"sj_div": "IS", "currency": "KRW", "fs_div": "OFS",
            "account_nm": "매출액", "thstrm_dt": "$year.01.01 ~ $year.12.31", "thstrm_amount": "$sales",
            "frmtrm_dt": "${year - 1}.01.01 ~ ${year - 1}.12.31", "frmtrm_amount": "$before"}]}}}"""

    private fun pensionOf(vararg months: Pair<String, Int>) =
        "NPS" to """{"months": {${months.joinToString { """"${it.first}": {"employees": ${it.second}, "hired": 0, "left": 0}""" }}}}"""

    @Test
    @DisplayName("소개글의 첫 문장만 옮기고, 소개글이 없으면 비운다")
    fun readsFirstSentence() {
        val payload = """{"info": {"description": "\n 물류 플랫폼을 만들어요. 34억원을 투자받았어요.\n둘째 줄"}}"""
        assertThat(read("WANTED" to payload).intro).isEqualTo("물류 플랫폼을 만들어요.")
        assertThat(read("WANTED" to "{}").intro).isNull()
        assertThat(read().intro).isNull()
    }

    @Test
    @DisplayName("매출 증가율은 같은 구분의 한 해 차이만 견준다")
    fun readsSalesGrowth() {
        assertThat(read(corporationOf(finance(2025, 132), finance(2024, 100))).salesGrowthPercent).isEqualTo(32)
        assertThat(read(corporationOf(finance(2025, 90), finance(2024, 100), finance(2023, 10))).salesGrowthPercent).isEqualTo(-10)
        assertThat(read(corporationOf(finance(2025, 132), finance(2024, 100, "110"))).salesGrowthPercent).isNull()
        assertThat(read(corporationOf(finance(2025, 132), finance(2023, 100))).salesGrowthPercent).isNull()
        assertThat(read(corporationOf(finance(2025, 132), finance(2024, 0))).salesGrowthPercent).isNull()
    }

    @Test
    @DisplayName("매출 증가율은 카드에 보이는 매출과 같은 출처로 계산한다")
    fun readsSalesGrowthFromShownSource() {
        val corporation = corporationOf(finance(2025, 200), finance(2024, 100))
        val sameYear = read(corporation, disclosureOf(2025, 150, 100))
        assertThat(sameYear.metrics.first().source).isEqualTo("DART")
        assertThat(sameYear.salesGrowthPercent).isEqualTo(50)
        assertThat(read(corporation, disclosureOf(2024, 100, 80)).salesGrowthPercent).isEqualTo(100)
        val wanted = "WANTED" to """{"summary": {"sales": {"total": 300, "source": "KODATA", "updatedAt": "2026-06-30"}}}"""
        assertThat(read(corporation, wanted).metrics.first().source).isEqualTo("KODATA")
        assertThat(read(corporation, wanted).salesGrowthPercent).isNull()
    }

    @Test
    @DisplayName("인원 증가율은 열두 달 또는 열한 달 전과 견준다")
    fun readsEmployeeGrowth() {
        assertThat(read(pensionOf("202611" to 60, "202512" to 50, "202511" to 40)).employeeGrowth).isEqualTo(EmployeeGrowthView(50, 12))
        assertThat(read(pensionOf("202611" to 60, "202512" to 50)).employeeGrowth).isEqualTo(EmployeeGrowthView(20, 11))
        assertThat(read(pensionOf("202611" to 60, "202606" to 50)).employeeGrowth).isNull()
        assertThat(read(pensionOf("202611" to 60, "202512" to 0)).employeeGrowth).isNull()
    }
}
