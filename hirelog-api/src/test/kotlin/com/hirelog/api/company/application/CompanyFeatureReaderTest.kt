package com.hirelog.api.company.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.port.CompanySourceRecord
import com.hirelog.api.company.application.view.CompanyFeatureView
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("추천에 쓰는 회사 값 테스트")
class CompanyFeatureReaderTest {
    private val mapper = jacksonObjectMapper()
    private val wanted = WantedCompanyReader(mapper)
    private val pension = CompanyPensionReader(mapper)
    private val corporation = CompanyCorporationReader(mapper)
    private val disclosure = CompanyDisclosureReader(mapper)
    private val summary = CompanySummaryReader(wanted, pension, corporation, disclosure)
    private val brief = CompanyBriefReader(wanted, pension, corporation, disclosure, summary)
    private val reader = CompanyFeatureReader(wanted, pension, corporation, disclosure, CompanyVentureReader(mapper))

    private fun read(vararg sources: CompanySourceRecord): CompanyFeatureView =
        CompanyRecord(1, "예시회사", sources.toList(), "WANTED").let { reader.read(it, brief.read(it)) }

    private fun fetched(
        source: String,
        payload: String,
    ) = CompanySourceRecord(source, "FETCHED", payload, null, LocalDateTime.now())

    private fun noMatch(
        source: String,
        reason: String,
    ) = CompanySourceRecord(source, "NO_MATCH", null, reason, LocalDateTime.now())

    private fun months(
        count: Int,
        left: Int,
    ) = (1..count).joinToString { """"2026${"%02d".format(it)}": {"employees": 50, "hired": 1, "left": $left}""" }

    @Test
    @DisplayName("카드와 같은 대표값에 추정 연봉과 설립연도를 더한다")
    fun readsValues() {
        val company =
            read(
                fetched(
                    "WANTED",
                    """{"info": {"foundedYear": 2015}, "summary": {"salary": {"salary": 60000000}, "sales": {"total": 900}}}""",
                ),
                fetched("ESTIMATE", """{"salary": 52000000, "month": "202611", "employees": 50, "amount": 1, "rate_permille": 95}"""),
            )

        assertThat(company.averageSalary).isEqualTo(60_000_000)
        assertThat(company.estimatedSalary).isEqualTo(52_000_000)
        assertThat(company.sales).isEqualTo(900)
        assertThat(company.foundedYear).isEqualTo(2015)
    }

    @Test
    @DisplayName("설립연도는 금융위 설립일을 먼저 쓴다")
    fun prefersRegisteredFoundation() {
        val company =
            read(
                fetched("WANTED", """{"info": {"foundedYear": 2015}}"""),
                fetched("FSC", """{"corporation": {"enpEstbDt": "20120301"}, "finances": []}"""),
            )
        assertThat(company.foundedYear).isEqualTo(2012)
    }

    @Test
    @DisplayName("퇴사자 비율은 열두 달치로 계산하고, 달이 모자라면 원티드 값을 쓴다")
    fun readsLeavers() {
        assertThat(read(fetched("NPS", """{"months": {${months(12, 1)}}}""")).leaverPercent).isEqualTo(24)
        assertThat(read(fetched("NPS", """{"months": {${months(5, 1)}}}""")).leaverPercent).isNull()
        val wanted = fetched("WANTED", """{"summary": {"employee": {"total": 40, "left": 10}}}""")
        assertThat(read(wanted).leaverPercent).isEqualTo(25)
        assertThat(read(wanted, fetched("NPS", """{"months": {${months(5, 1)}}}""")).leaverPercent).isEqualTo(25)
    }

    @Test
    @DisplayName("상장과 공시는 공시가 있거나 없다고 확인한 회사만 답하고 나머지는 모름이다")
    fun readsListing() {
        val listed = read(fetched("DART", """{"company": {"corp_cls": "K"}, "reports": {}}"""))
        assertThat(listed.isListed).isTrue()
        assertThat(listed.isDisclosed).isTrue()

        val unlisted = read(fetched("DART", """{"company": {"corp_cls": "E"}, "reports": {}}"""))
        assertThat(unlisted.isListed).isFalse()
        assertThat(unlisted.isDisclosed).isTrue()

        assertThat(read(noMatch("DART", "NO_REPORT")).isListed).isFalse()
        assertThat(read(noMatch("DART", "NO_REPORT")).isDisclosed).isFalse()
        assertThat(read(noMatch("DART", "NO_DART_NUMBER")).isListed).isNull()
        assertThat(read().isDisclosed).isNull()
    }

    @Test
    @DisplayName("벤처 확인은 유효한 확인서가 있을 때만 true 이고 명단에 없으면 false 다")
    fun readsVenture() {
        fun certificate(vararg endsOn: LocalDate?) =
            fetched("VENTURE", endsOn.joinToString(prefix = """{"certificates": [""", postfix = "]}") { """{"벤처유효종료일": "${it ?: ""}"}""" })
        val today = LocalDate.now()
        assertThat(read(certificate(today)).isVenture).isTrue()
        assertThat(read(certificate(today.minusDays(1))).isVenture).isFalse()
        // 끝나는 날을 못 읽은 확인서가 있으면 만료됐다고 할 수 없음
        assertThat(read(certificate(null)).isVenture).isNull()
        assertThat(read(certificate(null, today.minusDays(1))).isVenture).isNull()
        assertThat(read(certificate(null, today)).isVenture).isTrue()
        assertThat(read(noMatch("VENTURE", "NOT_LISTED")).isVenture).isFalse()
        assertThat(read(noMatch("VENTURE", "SEVERAL_MATCHED")).isVenture).isNull()
    }
}
