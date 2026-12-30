package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.common.infra.opensearch.OpenSearchConfig
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanySearchPort
import com.hirelog.api.company.application.view.CompanyFinanceView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import com.hirelog.api.company.application.view.CompanyNoMatchReason
import com.hirelog.api.company.application.view.CompanyPensionMonthView
import com.hirelog.api.company.application.view.CompanyProfileListView
import com.hirelog.api.company.application.view.CompanySourceStatus
import com.hirelog.api.company.application.view.CompanySourceView
import com.hirelog.api.company.application.view.CompanyVentureCertificateView
import com.hirelog.api.company.domain.ChosenWorkplace
import com.hirelog.api.company.infra.persistence.jdbc.CompanyAddJdbcAdapter
import com.hirelog.api.company.infra.persistence.jdbc.CompanyInfoJdbcQuery
import com.hirelog.api.company.infra.persistence.opensearch.CompanyOpenSearchAdapter
import com.hirelog.api.testinfra.PostgresJpaTestBase
import com.ninjasquad.springmockk.SpykBean
import io.mockk.every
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
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.testcontainers.containers.GenericContainer
import java.time.Duration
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
        CompanyCorporationReader::class,
        CompanyDisclosureReader::class,
        CompanyVentureReader::class,
        CompanyDetailReader::class,
        CompanySummaryReader::class,
        CompanyInfoJdbcQuery::class,
        CompanyBriefReader::class,
        CompanyIndexService::class,
        CompanyAddService::class,
        CompanyAddJdbcAdapter::class,
        CompanyOpenSearchAdapter::class,
        OpenSearchConfig::class,
    )
    class QueryConfig {
        private var now = 0L

        @Bean
        fun objectMapper(): ObjectMapper = jacksonObjectMapper()

        // 시험마다 새 자료를 읽도록 부를 때마다 11분씩 흐르는 시계
        @Bean
        fun briefCatalog(
            query: CompanyInfoQuery,
            reader: CompanyBriefReader,
        ) = CompanyBriefCatalog(query, reader) {
            now += Duration.ofMinutes(11).toNanos()
            now
        }
    }

    companion object {
        @JvmStatic
        val opensearch =
            GenericContainer("opensearchproject/opensearch:2.11.0")
                .withExposedPorts(9200)
                .withEnv("discovery.type", "single-node")
                .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                .withStartupTimeout(Duration.ofMinutes(3))
                .apply { start() }

        @DynamicPropertySource
        @JvmStatic
        fun openSearchProperties(registry: DynamicPropertyRegistry) {
            registry.add("opensearch.host") { opensearch.host }
            registry.add("opensearch.port") { opensearch.getMappedPort(9200) }
            registry.add("opensearch.scheme") { "http" }
            registry.add("opensearch.username") { "" }
            registry.add("opensearch.password") { "" }
        }
    }

    @Autowired
    private lateinit var service: CompanyProfileReadService

    @SpykBean
    private lateinit var searchPort: CompanySearchPort

    @Autowired
    private lateinit var indexService: CompanyIndexService

    @Autowired
    private lateinit var addService: CompanyAddService

    /** 목록은 색인을 읽으므로 저장한 값을 먼저 옮김 */
    private fun list(
        name: String?,
        page: Int,
        size: Int,
        filter: CompanyListFilter = CompanyListFilter(),
    ): PagedResult<CompanyProfileListView> {
        indexService.syncAll()
        return service.findPage(name, page, size, filter)
    }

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

    private fun finance(
        year: Int,
        kind: String,
        sales: String,
        profit: String,
        currency: String = "KRW",
    ) = """{"bizYear": "$year", "basDt": "${year}1231", "fnclDcd": "$kind", "curCd": "$currency",
            "enpSaleAmt": "$sales", "enpBzopPft": "$profit", "enpCrtmNpf": "-5"}"""

    private fun corporation(
        vararg finances: String,
        employees: String = "0",
    ) = """{"corporation": {"corpNm": "주식회사 예시", "enpRprFnm": "김예시", "corpRegMrktDcdNm": "코스닥",
            "enpEstbDt": "20120601", "enpBsadr": "서울특별시 서초구 사임당로 157", "enpEmpeCnt": "$employees",
            "enpPn1AvgSlryAmt": "0"}, "finances": [${finances.joinToString()}]}"""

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
        val found = detail.pension.data!!
        assertThat(found.workplaceName).isEqualTo("주식회사예시")
        assertThat(found.evidence).containsExactly("ADDRESS", "EMPLOYEES")
        assertThat(found.collectedAt).isEqualTo(LocalDate.of(2026, 12, 27))
        assertThat(found.months).containsExactly(
            CompanyPensionMonthView("2026-11", 70, 2, 1),
            CompanyPensionMonthView("2026-10", 68, 6, 2),
        )
        assertThat(detail.pension.status).isEqualTo(CompanySourceStatus.FETCHED)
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
        assertThat(detail.pension.data).isNull()
        assertThat(detail.pension.status).isEqualTo(CompanySourceStatus.NO_MATCH)
        assertThat(detail.pension.reason).isEqualTo(CompanyNoMatchReason.NO_EVIDENCE)
        // 내부 오류 문구는 화면으로 내보내지 않음
        assertThat(service.findDetail(failed)!!.pension.reason).isNull()
        assertThat(service.findDetail(failed)!!.pension.status).isEqualTo(CompanySourceStatus.FAILED)
        assertThat(service.findDetail(waiting)!!.pension.status).isEqualTo(CompanySourceStatus.PENDING)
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

        val page = list(null, 0, 2)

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
        assertThat(list(null, 1, 2).items.map { it.name }).containsExactly("다라")
    }

    @Test
    @DisplayName("원티드 연봉이 없으면 추정 연봉을 대신 붙인다")
    fun usesEstimateOnlyWhenWantedHasNoSalary() {
        val id = insertCompany("1", "가나")
        insertSource(id, "ESTIMATE", estimate)

        assertThat(
            list(null, 0, 20)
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

        assertThat(list(null, 0, 20).items).hasSize(3)
        val detail = service.findDetail(id)!!
        assertThat(
            detail.pension.data!!
                .months
                .map { it.month },
        ).containsExactly("2026-11")
        assertThat(detail.estimate).isNull()
        // 정해진 이유 값이 아니면 내보내지 않음
        assertThat(service.findDetail(unknown)!!.pension.reason).isNull()
    }

    @Test
    @DisplayName("금융위 값은 최근 연도와 연결부터 보여주고 0 으로 온 인원과 급여는 비운다")
    fun showsCorporation() {
        val id = insertCompany("1", "가나")
        insertSource(
            id,
            "FSC",
            corporation(
                finance(2024, "120", "100", "-10"),
                finance(2025, "120", "200", "20"),
                finance(2025, "110", "300", "30"),
                finance(2023, "120", "1", "1", currency = "USD"),
            ),
        )

        val found = service.findDetail(id)!!.corporation

        assertThat(found.status).isEqualTo(CompanySourceStatus.FETCHED)
        assertThat(found.data!!.corporationName).isEqualTo("주식회사 예시")
        assertThat(found.data!!.foundedOn).isEqualTo(LocalDate.of(2012, 6, 1))
        assertThat(found.data!!.employees).isNull()
        assertThat(found.data!!.averageSalary).isNull()
        assertThat(found.data!!.finances).containsExactly(
            CompanyFinanceView(LocalDate.of(2025, 12, 31), true, 300, 30, -5),
            CompanyFinanceView(LocalDate.of(2025, 12, 31), false, 200, 20, -5),
            CompanyFinanceView(LocalDate.of(2024, 12, 31), false, 100, -10, -5),
        )
    }

    @Test
    @DisplayName("금액의 쉼표와 소수를 읽고, 모르는 재무 구분은 별도로 적지 않는다")
    fun readsUnusualFinance() {
        val id = insertCompany("1", "가나")
        insertSource(
            id,
            "FSC",
            corporation(finance(2025, "120", "1,234.90", "1.2E3"), finance(2024, "130", "숫자 아님", "1E999")),
        )

        assertThat(
            service
                .findDetail(id)!!
                .corporation.data!!
                .finances,
        ).containsExactly(
            CompanyFinanceView(LocalDate.of(2025, 12, 31), false, 1234, 1200, -5),
            CompanyFinanceView(LocalDate.of(2024, 12, 31), null, null, null, -5),
        )
    }

    @Test
    @DisplayName("0 으로 온 매출은 상세에만 두고 요약에서 다른 출처를 가리지 않는다")
    fun ignoresZeroInSummary() {
        val id = insertCompany("1", "가", wantedSample())
        insertSource(id, "FSC", corporation(finance(2025, "120", "0", "0")))

        assertThat(
            service
                .findDetail(id)!!
                .corporation.data!!
                .finances
                .single()
                .sales,
        ).isZero()
        val summary =
            list(null, 0, 20)
                .items
                .single()
                .summary
        assertThat(summary.map { it.type }).doesNotContain(CompanyMetricType.OPERATING_PROFIT)
        assertThat(summary.first().source).isEqualTo("KODATA")
    }

    @Test
    @DisplayName("국민연금에서 확인하지 못한 회사는 금융위를 찾지 않은 까닭을 보여준다")
    fun showsWhyCorporationIsNotSearched() {
        val id = insertCompany("1", "가나")
        insertSource(id, "NPS", null, status = "NO_MATCH", reason = "NO_EVIDENCE")
        val waiting = insertCompany("2", "다라")
        insertSource(waiting, "NPS", pension)

        assertThat(service.findDetail(id)!!.corporation)
            .isEqualTo(CompanySourceView(CompanySourceStatus.NO_MATCH, CompanyNoMatchReason.BASIS_NOT_MATCHED, null))
        assertThat(service.findDetail(waiting)!!.corporation.status).isEqualTo(CompanySourceStatus.PENDING)
    }

    @Test
    @DisplayName("대표 매출과 영업이익은 기준일이 가장 나중인 값이고 같으면 금융위 연결이 먼저다")
    fun picksLatestFinance() {
        val old = insertCompany("1", "가", wantedSample())
        insertSource(old, "FSC", corporation(finance(2018, "120", "1", "2")))
        val same = insertCompany("2", "나", wantedSample())
        insertSource(same, "FSC", corporation(finance(2024, "120", "1", "2"), finance(2024, "110", "3", "4")))

        val summaries = list(null, 0, 20).items.map { it.summary.take(2) }

        assertThat(summaries).containsExactly(
            listOf(
                CompanyMetricView(CompanyMetricType.SALES, 28794424000, "KODATA", LocalDate.of(2024, 12, 31)),
                CompanyMetricView(CompanyMetricType.OPERATING_PROFIT, 2, "FSC", LocalDate.of(2018, 12, 31)),
            ),
            listOf(
                CompanyMetricView(CompanyMetricType.SALES, 3, "FSC", LocalDate.of(2024, 12, 31)),
                CompanyMetricView(CompanyMetricType.OPERATING_PROFIT, 4, "FSC", LocalDate.of(2024, 12, 31)),
            ),
        )
    }

    private fun disclosure(salary: String) =
        """
        {"company": {"corp_name": "(주)예시", "corp_cls": "K", "stock_code": "170790"},
         "reports": {"2024": {
           "finances": [{"fs_div": "OFS", "sj_div": "IS", "account_nm": "매출액", "currency": "KRW",
                         "thstrm_dt": "2024.01.01 ~ 2024.12.31", "thstrm_amount": "7,000"}],
           "employees": [{"fo_bbm": "전사", "sexdstn": "남", "sm": "10", "jan_salary_am": "$salary", "stlm_dt": "2024-12-31"}]}}}
        """.trimIndent()

    @Test
    @DisplayName("전자공시는 따로 보여주고 요약의 매출과 연봉에서 먼저 고른다")
    fun prefersDisclosureInSummary() {
        val id = insertCompany("1", "가", wantedSample())
        insertSource(id, "FSC", corporation(finance(2024, "110", "3", "4")))
        insertSource(id, "DART", disclosure("70,000,000"))
        val noSalary = insertCompany("2", "나", wantedSample())
        insertSource(noSalary, "DART", disclosure("-"))

        val found = service.findDetail(id)!!.disclosure
        assertThat(found.status).isEqualTo(CompanySourceStatus.FETCHED)
        assertThat(
            found.data!!
                .staff
                .single()
                .employees,
        ).isEqualTo(10)
        val summaries = list(null, 0, 20).items.map { it.summary }
        assertThat(summaries[0]).contains(
            CompanyMetricView(CompanyMetricType.SALES, 7000, "DART", LocalDate.of(2024, 12, 31)),
            CompanyMetricView(CompanyMetricType.OPERATING_PROFIT, 4, "FSC", LocalDate.of(2024, 12, 31)),
            CompanyMetricView(CompanyMetricType.AVERAGE_SALARY, 70_000_000, "DART", LocalDate.of(2024, 12, 31)),
        )
        assertThat(summaries[1].single { it.type == CompanyMetricType.AVERAGE_SALARY }.source).isEqualTo("NPS")
    }

    @Test
    @DisplayName("사업보고서가 없는 회사와 앞 출처에서 확인하지 못한 회사를 나눠 알려준다")
    fun showsWhyDisclosureIsEmpty() {
        val absent = insertCompany("1", "가")
        insertSource(absent, "FSC", corporation())
        insertSource(absent, "DART", null, status = "NO_MATCH", reason = "NO_REPORT")
        val unmatched = insertCompany("2", "나")
        insertSource(unmatched, "NPS", null, status = "NO_MATCH", reason = "NO_EVIDENCE")

        assertThat(service.findDetail(absent)!!.disclosure.reason).isEqualTo(CompanyNoMatchReason.NO_REPORT)
        assertThat(service.findDetail(unmatched)!!.disclosure.reason).isEqualTo(CompanyNoMatchReason.BASIS_NOT_MATCHED)
    }

    private fun certificate(
        start: String,
        end: String,
        product: String = "소프트웨어",
    ) = """{"업체명": "㈜예시", "대표자명(익명)": "김**", "벤처확인유형": "벤처투자유형", "주소": "서울특별시 마포구",
            "업종명(11차)": "응용 소프트웨어 개발 및 공급업", "주생산품": "$product", "벤처유효시작일": "$start",
            "벤처유효종료일": "$end", "벤처확인기관": "벤처기업확인기관"}"""

    @Test
    @DisplayName("벤처 확인은 나중에 받은 것부터 기간과 명단 기준일을 함께 보여준다")
    fun showsVentureCertificates() {
        val id = insertCompany("1", "가")
        val certificates =
            listOf(certificate("2023-06-07", "2026-06-06", product = ""), certificate("2026-06-07", "2029-06-06"))
        insertSource(
            id,
            "VENTURE",
            """{"listed_on": "2026-05-21", "evidence": ["DISTRICT", "REPRESENTATIVE"], "certificates": $certificates}""",
        )

        val found = service.findDetail(id)!!.venture

        assertThat(found.status).isEqualTo(CompanySourceStatus.FETCHED)
        assertThat(found.data!!.listedOn).isEqualTo(LocalDate.of(2026, 5, 21))
        assertThat(found.data!!.companyName).isEqualTo("㈜예시")
        assertThat(found.data!!.address).isEqualTo("서울특별시 마포구")
        assertThat(found.data!!.evidence).containsExactly("DISTRICT", "REPRESENTATIVE")
        assertThat(found.data!!.collectedAt).isEqualTo(LocalDate.of(2026, 12, 27))
        val industry = "응용 소프트웨어 개발 및 공급업"
        assertThat(found.data!!.certificates).containsExactly(
            CompanyVentureCertificateView(
                "벤처투자유형",
                LocalDate.of(2026, 6, 7),
                LocalDate.of(2029, 6, 6),
                industry,
                "소프트웨어",
            ),
            CompanyVentureCertificateView(
                "벤처투자유형",
                LocalDate.of(2023, 6, 7),
                LocalDate.of(2026, 6, 6),
                industry,
                null,
            ),
        )
    }

    @Test
    @DisplayName("벤처명단은 앞 출처와 상관없이 찾고, 없으면 명단에 없다고 알려준다")
    fun showsWhyVentureIsEmpty() {
        val absent = insertCompany("1", "가")
        insertSource(absent, "VENTURE", null, status = "NO_MATCH", reason = "NOT_LISTED")
        val waiting = insertCompany("2", "나")
        insertSource(waiting, "NPS", null, status = "NO_MATCH", reason = "NO_EVIDENCE")

        assertThat(service.findDetail(absent)!!.venture.reason).isEqualTo(CompanyNoMatchReason.NOT_LISTED)
        assertThat(service.findDetail(waiting)!!.venture.status).isEqualTo(CompanySourceStatus.PENDING)
    }

    @Test
    @DisplayName("원티드 이름과 다른 국민연금 사업장 이름과 고른 사업장 이름으로도 찾는다")
    fun searchesByWorkplaceName() {
        val pensioned = insertCompany("11", "서비스하나")
        insertSource(pensioned, "NPS", pension)
        val chosen = insertCompany("12", "서비스둘")
        insertSource(chosen, "CHOSEN", """{"name": "주식회사 고른법인", "businessNo": "111111", "address": "서울"}""")

        assertThat(list("주식회사예시", 0, 20).items.map { it.id }).containsExactly(pensioned)
        assertThat(list("고른법인", 0, 20).items.map { it.id }).containsExactly(chosen)
    }

    // devkit:test-change 목록 검색이 DB 부분 일치에서 색인 검색으로 바뀌어 기호를 빼고 견줌. 이전 기대는 기호도 글자로 비교
    @Test
    @DisplayName("이름으로 찾고 기호는 빼고 비교한다")
    fun searchesByName() {
        insertCompany("1", "예시Tech")
        insertCompany("2", "100%회사")

        assertThat(list(" tech ", 0, 20).items.map { it.name }).containsExactly("예시Tech")
        assertThat(list("100%", 0, 20).items.map { it.name }).containsExactly("100%회사")
        assertThat(list("%", 0, 20).items).isEmpty()
        assertThat(list("없는", 0, 20).items).isEmpty()
        assertThatThrownBy { list(null, 0, 101) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun namesBy(
        filter: CompanyListFilter,
        query: String? = null,
    ) = list(query, 0, 20, filter).items.map { it.name }

    private fun byMetrics(condition: CompanyMetricCondition) = namesBy(CompanyListFilter(metrics = condition))

    /** 가나: 70명, 매출 287억, 평균 연봉 5,215만. 나다: 추정 연봉 4,865만. 다라: 값 없음 */
    private fun insertFilterSamples() {
        val full = insertCompany("1", "가나", wantedSample())
        insertSource(full, "NPS", pension)
        val estimated = insertCompany("2", "나다")
        insertSource(estimated, "ESTIMATE", estimate)
        insertCompany("3", "다라", """{"info": {"name": "다라", "industryName": "제조"}, "summary": null}""")
    }

    @Test
    @DisplayName("인원과 매출 구간으로 거르고 값이 없는 회사는 뺀다")
    fun filtersByEmployeesAndSales() {
        insertFilterSamples()

        assertThat(byMetrics(CompanyMetricCondition(employees = setOf(EmployeeRange.FROM_50)))).containsExactly("가나")
        assertThat(byMetrics(CompanyMetricCondition(employees = setOf(EmployeeRange.UNDER_50)))).isEmpty()
        assertThat(byMetrics(CompanyMetricCondition(sales = SalesRange.entries.toSet()))).containsExactly("가나")
    }

    @Test
    @DisplayName("연봉은 평균 연봉으로, 없으면 추정 연봉으로 거른다")
    fun filtersBySalary() {
        insertFilterSamples()

        assertThat(byMetrics(CompanyMetricCondition(minSalary = 40_000_000))).containsExactly("가나", "나다")
        assertThat(byMetrics(CompanyMetricCondition(minSalary = 50_000_000))).containsExactly("가나")
    }

    @Test
    @DisplayName("업종과 이름을 함께 걸면 모두 맞는 회사만 남고 건수와 쪽이 맞는다")
    fun filtersByIndustryWithNameAndPaging() {
        insertFilterSamples()

        assertThat(namesBy(CompanyListFilter(industry = "제조"))).containsExactly("다라")
        assertThat(namesBy(CompanyListFilter(industry = "IT, 컨텐츠"), query = "가")).containsExactly("가나")
        assertThat(namesBy(CompanyListFilter(industry = "제조"), query = "가")).isEmpty()

        val second = list(null, 1, 1, CompanyListFilter(metrics = CompanyMetricCondition(minSalary = 1)))
        assertThat(second.totalElements).isEqualTo(2)
        assertThat(second.items.map { it.name }).containsExactly("나다")
        assertThat(list(null, Int.MAX_VALUE, 100, CompanyListFilter(industry = "IT")).items).isEmpty()
    }

    @Test
    @DisplayName("업종 선택지는 회사가 많은 것부터 준다")
    fun listsIndustriesByCount() {
        insertCompany("1", "가")
        insertCompany("2", "나")
        insertCompany("3", "다", """{"info": {"name": "다", "industryName": "제조"}, "summary": null}""")
        insertCompany("4", "라", """{"info": {"name": "라"}, "summary": null}""")

        assertThat(service.findIndustries()).containsExactly("IT", "제조")
    }

    @Test
    @DisplayName("원티드 정보를 아직 모으지 못한 회사는 목록에 넣지 않는다")
    fun hidesUncollectedCompany() {
        jdbc.update("INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', '1', '가나')")

        assertThat(list(null, 0, 20).totalElements).isZero()
    }

    @Test
    @DisplayName("추가한 회사는 원티드를 모으기 전에도 목록과 상세에 보이고 다시 추가해도 한 곳이다")
    fun addsCompany() {
        val workplace = ChosenWorkplace("주식회사 새회사", "123456", "서울특별시 관악구 관악로")

        val id = addService.add("777", workplace).id

        assertThat(addService.add("777", workplace).id).isEqualTo(id)
        assertThat(service.findPage("새회사", 0, 20).items.map { it.id }).containsExactly(id)
        assertThat(service.findDetail(id)!!.pension.status).isEqualTo(CompanySourceStatus.PENDING)
        assertThat(service.findDetail(id)!!.wantedStatus).isEqualTo(CompanySourceStatus.PENDING)
    }

    @Test
    @DisplayName("수집기가 버린 사업장 자리는 다시 고를 수 있고, 아직 안 읽은 원티드는 수집 중이다")
    fun choosesAgainAfterRejection() {
        val id = addService.add("778", null).id
        jdbc.update(
            "INSERT INTO company_source_data (company_profile_id, source, status, last_error)" +
                " VALUES (?, 'CHOSEN', 'NO_MATCH', 'NO_EVIDENCE')",
            id,
        )

        addService.add("778", ChosenWorkplace("주식회사 새회사", "123456", "서울"))

        assertThat(chosenCount(id)).isEqualTo(1)
        assertThat(
            jdbc.queryForObject(
                "SELECT status FROM company_source_data WHERE company_profile_id = ? AND source = 'CHOSEN'",
                String::class.java,
                id,
            ),
        ).isEqualTo("FETCHED")
        assertThat(service.findDetail(id)!!.wantedStatus).isEqualTo(CompanySourceStatus.PENDING)
    }

    @Test
    @DisplayName("국민연금 사업장만으로 추가한 회사는 원티드를 기다리지 않는다")
    fun doesNotWaitForWanted() {
        val id = addService.add(null, ChosenWorkplace("주식회사 새회사", "123456", "서울특별시 관악구 관악로")).id

        assertThat(service.findDetail(id)!!.wantedStatus).isEqualTo(CompanySourceStatus.NO_MATCH)
    }

    @Test
    @DisplayName("잘못된 주소와, 원티드에서 사라진 회사의 주소만으로는 추가하지 않는다")
    fun rejectsBadCompany() {
        val id = insertProfile("999", "사라진 회사")
        jdbc.update("INSERT INTO company_source_data (company_profile_id, source, status) VALUES (?, 'WANTED', 'GONE')", id)

        assertThatThrownBy { addService.add("not-a-company", null) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { addService.add("999", null) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThat(chosenCount(id)).isZero()

        // 국민연금 사업장이 있으면 원티드가 없어도 등록
        assertThat(addService.add("999", ChosenWorkplace("새회사", "123456", "서울")).visible).isTrue()
    }

    @Test
    @DisplayName("이름 없이 남아 있던 회사는 고른 사업장 이름을 받는다")
    fun namesNamelessProfile() {
        val id = insertProfile("1000", "")

        addService.add("1000", ChosenWorkplace("주식회사 새회사", "123456", "서울"))

        assertThat(service.findDetail(id)!!.name).isEqualTo("주식회사 새회사")
    }

    // 시험 트랜잭션을 끄고 컨트롤러처럼 트랜잭션 없이 부름
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("목록 검색은 DB 트랜잭션을 연 채 외부 검색을 부르지 않는다")
    fun searchesOutsideTransaction() {
        var inTransaction: Boolean? = null
        every { searchPort.search(any(), any(), any(), any()) } answers {
            inTransaction = TransactionSynchronizationManager.isActualTransactionActive()
            callOriginal()
        }

        service.findPage("없는회사", 0, 20)

        assertThat(inTransaction).isFalse()
    }

    @Test
    @DisplayName("검색어가 100자를 넘으면 받지 않는다")
    fun rejectsLongKeyword() {
        assertThatThrownBy { list("가".repeat(101), 0, 20) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun insertProfile(
        externalId: String,
        name: String,
    ): Long =
        jdbc.queryForObject(
            "INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', ?, ?) RETURNING id",
            Long::class.java,
            externalId,
            name,
        )!!

    private fun chosenCount(id: Long): Int =
        jdbc.queryForObject(
            "SELECT count(*) FROM company_source_data WHERE company_profile_id = ? AND source = 'CHOSEN'",
            Int::class.java,
            id,
        )!!

    @Test
    @DisplayName("원티드 없이 국민연금 사업장만 골라도 등록되고 검색된다")
    fun addsByWorkplaceOnly() {
        val workplace = ChosenWorkplace("주식회사 알로", "123456", "서울특별시 관악구")

        val added = addService.add(null, workplace)

        assertThat(added.visible).isTrue()
        assertThat(addService.add(null, workplace).id).isEqualTo(added.id)
        assertThat(list("알로", 0, 20).items.map { it.id }).containsExactly(added.id)
    }

    @Test
    @DisplayName("원티드 주소만 넣으면 등록되고 모은 뒤에 보인다")
    fun addsByWantedOnly() {
        val added = addService.add("4321", null)

        assertThat(added.visible).isFalse()
        assertThatThrownBy { addService.add(null, null) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
