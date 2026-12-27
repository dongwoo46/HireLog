package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import com.hirelog.api.company.infra.persistence.jdbc.CompanyInfoJdbcQuery
import com.hirelog.api.testinfra.PostgresJpaTestBase
import org.assertj.core.api.Assertions.assertThat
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
@Import(CompanyInfoDbTest.QueryConfig::class)
@DisplayName("공고의 회사 정보 조회 DB 테스트")
class CompanyInfoDbTest : PostgresJpaTestBase() {
    @Configuration
    @AutoConfigurationPackage(basePackages = ["com.hirelog.api"])
    @Import(
        CompanyInfoReadService::class,
        WantedCompanyReader::class,
        CompanyPensionReader::class,
        CompanyCorporationReader::class,
        CompanyDisclosureReader::class,
        CompanySummaryReader::class,
        CompanyInfoJdbcQuery::class,
    )
    class QueryConfig {
        @Bean
        fun objectMapper(): ObjectMapper = jacksonObjectMapper()
    }

    @Autowired
    private lateinit var service: CompanyInfoReadService

    @Autowired
    private lateinit var query: CompanyInfoJdbcQuery

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    private val postingUrl = "https://www.wanted.co.kr/wd/1"

    private fun insertPosting(companyId: Int = 7) {
        jdbc.update(
            """
            INSERT INTO crawl_candidate (url, platform, brand_name, position_name, detail)
            VALUES (?, 'WANTED', '예시회사', '백엔드', ?::jsonb)
            """,
            postingUrl,
            """{"payload": {"company": {"company_id": $companyId}}}""",
        )
    }

    private fun insertCompany(
        payload: String?,
        status: String = "FETCHED",
    ) {
        val profileId =
            jdbc.queryForObject(
                "INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', '7', '예시회사') RETURNING id",
                Long::class.java,
            )
        jdbc.update(
            """
            INSERT INTO company_source_data (company_profile_id, source, status, payload, fetched_at)
            VALUES (?, 'WANTED', ?, ?::jsonb, CASE WHEN ?::text IS NULL THEN NULL ELSE TIMESTAMP '2026-12-27 01:00' END)
            """,
            profileId,
            status,
            payload,
            payload,
        )
    }

    @Test
    @DisplayName("소개와 수치를 출처, 기준일과 함께 보여준다")
    fun readsCompanyWithSources() {
        insertPosting()
        insertCompany(javaClass.getResource("/crawl/wanted_company.json")!!.readText())

        val info = service.findByPostingUrl(postingUrl)!!

        assertThat(info.name).isEqualTo("예시회사")
        assertThat(info.companyId).isEqualTo(
            jdbc.queryForObject("SELECT id FROM company_profile", Long::class.java),
        )
        assertThat(info.summary.map { it.type }).containsExactly(
            CompanyMetricType.SALES,
            CompanyMetricType.EMPLOYEES,
            CompanyMetricType.AVERAGE_SALARY,
        )
        assertThat(info.description).isEqualTo("회사 소개")
        assertThat(info.industry).isEqualTo("IT, 컨텐츠")
        assertThat(info.foundedYear).isEqualTo(2020)
        assertThat(info.address).isEqualTo("서울 관악구 1")
        assertThat(info.homepage).isEqualTo("www.example.com")
        assertThat(info.corporationType).isEqualTo("주식회사")
        assertThat(info.tags).containsExactly("스톡옵션", "51~300명")
        assertThat(info.collectedAt).isEqualTo(LocalDate.of(2026, 12, 27))
        assertThat(info.metrics).containsExactly(
            CompanyMetricView(CompanyMetricType.SALES, 28794424000, "KODATA", LocalDate.of(2024, 12, 31)),
            CompanyMetricView(CompanyMetricType.AVERAGE_SALARY, 52154032, "NPS", LocalDate.of(2026, 12, 4)),
            CompanyMetricView(CompanyMetricType.EMPLOYEES, 70, "NPS", LocalDate.of(2026, 12, 4)),
        )
    }

    @Test
    @DisplayName("수치가 없는 회사는 소개만 보여준다")
    fun readsCompanyWithoutMetrics() {
        insertPosting()
        insertCompany("""{"info": {"name": "예시회사", "description": ""}, "summary": null}""")

        val info = service.findByPostingUrl(postingUrl)!!

        assertThat(info.metrics).isEmpty()
        assertThat(info.description).isNull()
        assertThat(info.tags).isEmpty()
    }

    @Test
    @DisplayName("아직 모으지 못했거나 다른 회사의 정보뿐이면 보여주지 않는다")
    fun hidesUncollectedCompany() {
        assertThat(service.findByPostingUrl(postingUrl)).isNull()

        insertPosting(companyId = 8)
        insertCompany("""{"info": {"name": "예시회사"}, "summary": null}""")
        assertThat(service.findByPostingUrl(postingUrl)).isNull()
    }

    @Test
    @DisplayName("읽기에 실패한 회사는 보여주지 않는다")
    fun hidesFailedCompany() {
        insertPosting()
        insertCompany(payload = null, status = "PENDING")

        assertThat(service.findByPostingUrl(postingUrl)).isNull()
    }

    @Test
    @DisplayName("여러 공고의 회사를 한 번에 찾고, 회사를 모르는 공고는 뺀다")
    fun findsCompaniesByPostings() {
        insertPosting()
        insertCompany("""{"info": {"name": "예시회사"}}""")
        val known = insertSummary(postingUrl)
        val unknown = insertSummary("https://www.wanted.co.kr/wd/2")

        val found = query.findByPostingIds(listOf(known, unknown))

        assertThat(found.keys).containsExactly(known)
        assertThat(found.getValue(known).sources).hasSize(1)
        assertThat(query.findPostingIds(listOf(found.getValue(known).id))).containsExactly(known)
        assertThat(query.findAll().map { it.name }).containsExactly("예시회사")
        assertThat(query.findByPostingIds(emptyList())).isEmpty()
        assertThat(query.findPostingIds(emptyList())).isEmpty()
    }

    // 외래 키가 없는 칸은 아무 값이나 넣음
    private fun insertSummary(url: String): Long =
        jdbc.queryForObject(
            """
            INSERT INTO job_summary (job_snapshot_id, brand_id, brand_name, position_id, position_name, brand_position_id,
                                     brand_position_name, position_category_id, position_category_name, career_type, summary_text,
                                     responsibilities, required_qualifications, llm_provider, llm_model, source_url, is_active,
                                     created_at, updated_at, version)
            VALUES ((SELECT count(*) + 1 FROM job_summary), 1, '예시회사', 1, 'x', 1, 'x', 1, 'x', 'BOTH', '', '', '', 'NONE', 'NONE', ?, true,
                    now(), now(), 0)
            RETURNING id
            """,
            Long::class.java,
            url,
        )!!
}
