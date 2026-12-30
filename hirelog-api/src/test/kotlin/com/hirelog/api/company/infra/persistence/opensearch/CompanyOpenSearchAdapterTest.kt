package com.hirelog.api.company.infra.persistence.opensearch

import com.hirelog.api.common.infra.opensearch.OpenSearchConfig
import com.hirelog.api.company.application.CompanyListFilter
import com.hirelog.api.company.application.CompanyMetricCondition
import com.hirelog.api.company.application.EmployeeRange
import com.hirelog.api.company.application.SalesRange
import com.hirelog.api.company.application.port.CompanyDocument
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.opensearch.client.opensearch.OpenSearchClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.GenericContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.Duration

@SpringBootTest(classes = [OpenSearchConfig::class], webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Testcontainers
@DisplayName("회사 검색 색인 테스트")
class CompanyOpenSearchAdapterTest {
    companion object {
        @Container
        @JvmStatic
        val opensearch =
            GenericContainer("opensearchproject/opensearch:2.11.0")
                .withExposedPorts(9200)
                .withEnv("discovery.type", "single-node")
                .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                .withStartupTimeout(Duration.ofMinutes(3))

        @DynamicPropertySource
        @JvmStatic
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("opensearch.host") { opensearch.host }
            registry.add("opensearch.port") { opensearch.getMappedPort(9200) }
            registry.add("opensearch.scheme") { "http" }
            registry.add("opensearch.username") { "" }
            registry.add("opensearch.password") { "" }
        }
    }

    @Autowired
    private lateinit var client: OpenSearchClient

    private val adapter by lazy { CompanyOpenSearchAdapter(client) }

    private val kakaoPay =
        CompanyDocument(1, "(주)카카오 페이", industry = "금융", employees = 900, sales = 500_000_000_000, salary = 90_000_000)
    private val kakao =
        CompanyDocument(2, "주식회사 카카오", industry = "IT", employees = 4000, texts = listOf("메신저 플랫폼", "판교"))
    private val toss =
        CompanyDocument(3, "비바리퍼블리카", aliases = listOf("토스(Toss)"), industry = "금융", texts = listOf("카카오 페이와 경쟁하는 간편송금"))

    @BeforeEach
    fun index() {
        adapter.replaceAll { listOf(kakaoPay, kakao, toss) }
    }

    private fun ids(
        keyword: String,
        filter: CompanyListFilter = CompanyListFilter(),
    ) = adapter.search(keyword, filter.toCriteria(), 0, 20).ids

    @Test
    @DisplayName("법인 표기와 띄어쓰기가 달라도 이름으로 찾고, 이름 일치가 소개글 일치보다 위에 온다")
    fun findsByNormalizedName() {
        assertThat(ids("카카오페이")).containsExactly(1)
        assertThat(ids("카카오 페이")).containsExactly(1, 3)
        assertThat(ids("(주) 카카오")).startsWith(2, 1)
        assertThat(ids("㈜카카오 페이").first()).isEqualTo(1)
    }

    @Test
    @DisplayName("한 글자와 이름 가운데 글자, 다른 이름, 대소문자 차이로도 찾는다")
    fun findsByPartialName() {
        assertThat(ids("페")).containsExactly(1)
        assertThat(ids("리퍼블")).containsExactly(3)
        assertThat(ids("toss")).containsExactly(3)
    }

    @Test
    @DisplayName("업종과 소개글의 일부로도 찾는다")
    fun findsByCompanyInfo() {
        assertThat(ids("메신저")).containsExactly(2)
        assertThat(ids("간편송금")).containsExactly(3)
        assertThat(ids("없는회사")).isEmpty()
        assertThat(ids("%")).isEmpty()
    }

    @Test
    @DisplayName("검색어가 없으면 이름 순서로 쪽을 나눈다")
    fun pagesByName() {
        val first = adapter.search("", CompanyListFilter().toCriteria(), 0, 2)

        assertThat(first.total).isEqualTo(3)
        assertThat(first.ids).containsExactly(3, 2)
        assertThat(adapter.search("", CompanyListFilter().toCriteria(), 1, 2).ids).containsExactly(1)
    }

    @Test
    @DisplayName("업종, 인원, 매출, 연봉 조건은 모두 맞아야 하고 값이 없는 회사는 빠진다")
    fun filters() {
        val industry = CompanyListFilter(industry = "금융")
        val large = CompanyListFilter(CompanyMetricCondition(employees = setOf(EmployeeRange.FROM_300, EmployeeRange.FROM_1000)))
        val rich = CompanyListFilter(CompanyMetricCondition(sales = setOf(SalesRange.FROM_100B), minSalary = 80_000_000))

        assertThat(ids("", industry)).containsExactly(3, 1)
        assertThat(ids("", large)).containsExactly(2, 1)
        assertThat(ids("", rich)).containsExactly(1)
        assertThat(ids("카카오", industry)).containsExactly(1, 3)
    }

    @Test
    @DisplayName("다시 색인하면 사라진 회사는 빠지고 하나만 넣어도 바로 찾는다")
    fun replacesAndSaves() {
        adapter.replaceAll { listOf(kakao) }
        assertThat(ids("")).containsExactly(2)

        adapter.save(toss)
        assertThat(ids("toss")).containsExactly(3)

        adapter.replaceAll { emptyList() }
        assertThat(ids("")).isEmpty()
    }

    @Test
    @DisplayName("다시 색인하려고 읽는 사이에 추가된 회사는 지우지 않는다")
    fun keepsCompanyAddedDuringSync() {
        adapter.replaceAll { listOf(kakao) }

        adapter.replaceAll {
            adapter.save(toss)
            listOf(kakao)
        }

        assertThat(ids("")).containsExactly(3, 2)
    }
}
