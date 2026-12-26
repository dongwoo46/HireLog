package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import com.hirelog.api.company.application.view.CompanyNoMatchReason
import com.hirelog.api.company.application.view.CompanyPensionMonthView
import com.hirelog.api.company.application.view.CompanySourceStatus
import com.hirelog.api.company.infra.persistence.jdbc.CompanyInfoJdbcQuery
import com.hirelog.api.testinfra.PostgresJpaTestBase
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.AutoConfigurationPackage
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DataJpaTest
@Import(CompanyProfileDbTest.QueryConfig::class)
@DisplayName("회사 목록과 상세 조회 DB 테스트")
class CompanyProfileDbTest : PostgresJpaTestBase() {
    @Configuration
    @AutoConfigurationPackage(basePackages = ["com.hirelog.api"])
    @Import(
        CompanyProfileReadService::class,
        WantedCompanyReader::class,
        CompanyPensionReader::class,
        CompanySummaryReader::class,
        CompanyInfoJdbcQuery::class,
    )
    class QueryConfig {
        @Bean
        fun objectMapper(): ObjectMapper = jacksonObjectMapper()
    }

    @Autowired
    private lateinit var service: CompanyProfileReadService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    private val pension =
        """
        {"match": {"business_no": "299810", "evidence": ["ADDRESS", "EMPLOYEES"]},
         "workplace": {"name": "주식회사예시", "address": "서울특별시 관악구 관악로", "industry": "소프트웨어", "joined_on": "20200526"},
         "months": {"202610": {"employees": 68, "amount": 26000000, "hired": 6, "left": 2},
                    "202611": {"employees": 70, "amount": 26961980, "hired": 2, "left": 1}}}
        """.trimIndent()
    private val estimate =
        """{"salary": 48653196, "month": "202611", "employees": 70, "amount": 26961980, "rate_permille": 95}"""

    private fun insertCompany(
        externalId: String,
        name: String,
        payload: String = """{"info": {"name": "$name", "industryName": "IT"}, "summary": null}""",
    ): Long {
        val id =
            jdbc.queryForObject(
                "INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', ?, ?) RETURNING id",
                Long::class.java,
                externalId,
                name,
            )!!
        insertSource(id, "WANTED", payload)
        return id
    }

    private fun insertSource(
        id: Long,
        source: String,
        payload: String?,
        status: String = "FETCHED",
        reason: String? = null,
    ) {
        jdbc.update(
            """
            INSERT INTO company_source_data (company_profile_id, source, status, payload, last_error, fetched_at)
            VALUES (?, ?, ?, ?::jsonb, ?, TIMESTAMP '2026-12-27 01:00')
            """,
            id,
            source,
            status,
            payload,
            reason,
        )
    }

    private fun wantedSample() = javaClass.getResource("/crawl/wanted_company.json")!!.readText()

    @Test
    @DisplayName("상세는 출처마다 값을 따로 보여준다")
    fun showsEverySourceSeparately() {
        val id = insertCompany("7", "예시회사", wantedSample())
        insertSource(id, "NPS", pension)
        insertSource(id, "ESTIMATE", estimate)

        val detail = service.findDetail(id)!!

        assertThat(detail.name).isEqualTo("예시회사")
        assertThat(detail.wanted!!.metrics.map { it.type }).contains(CompanyMetricType.SALES)
        val found = detail.pension!!
        assertThat(found.workplaceName).isEqualTo("주식회사예시")
        assertThat(found.evidence).containsExactly("ADDRESS", "EMPLOYEES")
        assertThat(found.collectedAt).isEqualTo(LocalDate.of(2026, 12, 27))
        assertThat(found.months).containsExactly(
            CompanyPensionMonthView("2026-11", 70, 2, 1),
            CompanyPensionMonthView("2026-10", 68, 6, 2),
        )
        assertThat(detail.pensionStatus).isEqualTo(CompanySourceStatus.FETCHED)
        assertThat(detail.estimate!!.salary).isEqualTo(48653196)
        assertThat(detail.estimate!!.month).isEqualTo("2026-11")
        assertThat(detail.estimate!!.ratePercent).isEqualTo("9.5")
    }

    @Test
    @DisplayName("확인하지 못한 출처는 이유를, 아직 읽지 않은 출처는 대기를 보여준다")
    fun showsWhySourceIsEmpty() {
        val unmatched = insertCompany("7", "가")
        insertSource(unmatched, "NPS", null, status = "NO_MATCH", reason = "NO_EVIDENCE")
        val failed = insertCompany("8", "나")
        insertSource(failed, "NPS", null, status = "PENDING", reason = "GovApiError: HTTP 500")
        val waiting = insertCompany("9", "다")

        val detail = service.findDetail(unmatched)!!
        assertThat(detail.pension).isNull()
        assertThat(detail.pensionStatus).isEqualTo(CompanySourceStatus.NO_MATCH)
        assertThat(detail.pensionReason).isEqualTo(CompanyNoMatchReason.NO_EVIDENCE)
        // 내부 오류 문구는 화면으로 내보내지 않음
        assertThat(service.findDetail(failed)!!.pensionReason).isNull()
        assertThat(service.findDetail(failed)!!.pensionStatus).isEqualTo(CompanySourceStatus.FAILED)
        assertThat(service.findDetail(waiting)!!.pensionStatus).isEqualTo(CompanySourceStatus.PENDING)
        assertThat(service.findDetail(0)).isNull()
    }

    @Test
    @DisplayName("목록은 이름 순서로 나누고 회사마다 대표값을 붙인다")
    fun listsCompaniesByName() {
        insertCompany("1", "다라")
        val first = insertCompany("2", "가나", wantedSample())
        insertSource(first, "NPS", pension)
        insertSource(first, "ESTIMATE", estimate)
        insertCompany("3", "나다")

        val page = service.findPage(null, 0, 2)

        assertThat(page.totalElements).isEqualTo(3)
        assertThat(page.items.map { it.name }).containsExactly("가나", "나다")
        assertThat(page.items[0].id).isEqualTo(first)
        assertThat(page.items[0].industry).isEqualTo("IT, 컨텐츠")
        assertThat(page.items[0].summary).containsExactly(
            CompanyMetricView(CompanyMetricType.SALES, 28794424000, "KODATA", LocalDate.of(2024, 12, 31)),
            CompanyMetricView(CompanyMetricType.EMPLOYEES, 70, "NPS", LocalDate.of(2026, 11, 30)),
            CompanyMetricView(CompanyMetricType.AVERAGE_SALARY, 52154032, "NPS", LocalDate.of(2026, 12, 4)),
            CompanyMetricView(CompanyMetricType.ESTIMATED_SALARY, 48653196, "NPS", LocalDate.of(2026, 11, 30)),
        )
        assertThat(page.items[1].summary).isEmpty()
        assertThat(service.findPage(null, 1, 2).items.map { it.name }).containsExactly("다라")
    }

    @Test
    @DisplayName("원티드 연봉이 없으면 추정 연봉을 대신 붙인다")
    fun usesEstimateOnlyWhenWantedHasNoSalary() {
        val id = insertCompany("1", "가나")
        insertSource(id, "ESTIMATE", estimate)

        assertThat(
            service
                .findPage(null, 0, 20)
                .items
                .single()
                .summary,
        ).containsExactly(
            CompanyMetricView(CompanyMetricType.ESTIMATED_SALARY, 48653196, "NPS", LocalDate.of(2026, 11, 30)),
        )
    }

    @Test
    @DisplayName("한 회사의 값이 깨져도 그 값만 비우고 목록과 상세를 보여준다")
    fun isolatesBrokenValues() {
        val id = insertCompany("1", "가나")
        insertSource(id, "NPS", pension.replace("202610", "2026-10"))
        insertSource(id, "ESTIMATE", estimate.replace("202611", "?"))
        insertCompany("2", "다라")
        val unknown = insertCompany("3", "마바")
        insertSource(unknown, "NPS", null, status = "NO_MATCH", reason = "GovApiError: HTTP 500")

        assertThat(service.findPage(null, 0, 20).items).hasSize(3)
        val detail = service.findDetail(id)!!
        assertThat(detail.pension!!.months.map { it.month }).containsExactly("2026-11")
        assertThat(detail.estimate).isNull()
        // 정해진 이유 값이 아니면 내보내지 않음
        assertThat(service.findDetail(unknown)!!.pensionReason).isNull()
    }

    @Test
    @DisplayName("이름으로 찾고 와일드카드 글자는 그대로 비교한다")
    fun searchesByName() {
        insertCompany("1", "예시Tech")
        insertCompany("2", "100%회사")

        assertThat(service.findPage(" tech ", 0, 20).items.map { it.name }).containsExactly("예시Tech")
        assertThat(service.findPage("%", 0, 20).items.map { it.name }).containsExactly("100%회사")
        assertThat(service.findPage("없는", 0, 20).items).isEmpty()
        assertThatThrownBy { service.findPage(null, 0, 101) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    @DisplayName("원티드 정보를 아직 모으지 못한 회사는 목록에 넣지 않는다")
    fun hidesUncollectedCompany() {
        jdbc.update("INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', '1', '가나')")

        assertThat(service.findPage(null, 0, 20).totalElements).isZero()
    }
}
