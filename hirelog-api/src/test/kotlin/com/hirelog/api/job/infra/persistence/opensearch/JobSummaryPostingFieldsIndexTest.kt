package com.hirelog.api.job.infra.persistence.opensearch

import com.hirelog.api.common.infra.opensearch.OpenSearchConfig
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.job.application.summary.port.JobSummaryCommand
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.domain.model.JobSummary
import com.hirelog.api.job.domain.type.PostingStatus
import com.hirelog.api.job.infra.persistence.opensearch.JobSummaryIndexConstants.INDEX_NAME
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.opensearch.client.opensearch.OpenSearchClient
import org.opensearch.client.opensearch._types.Refresh
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.GenericContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.Duration
import java.time.LocalDate

@SpringBootTest(classes = [OpenSearchConfig::class], webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Testcontainers
@DisplayName("마감 여부 색인 테스트")
class JobSummaryPostingFieldsIndexTest {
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

    private val summaryCommand = mockk<JobSummaryCommand>()
    private val today = LocalDate.now()

    // 배포 전 색인. nori 플러그인이 없는 이미지라 필요한 필드만 직접 만듦
    @BeforeEach
    fun createOldIndex() {
        if (client.indices().exists { it.index(INDEX_NAME) }.value()) {
            client.indices().delete { it.index(INDEX_NAME) }
        }
        client.indices().create { request ->
            request.index(INDEX_NAME).mappings { m ->
                m.properties("id") { p -> p.long_ { it } }.properties("createdAt") { p -> p.date { it } }
            }
        }
    }

    private fun putDocument(
        id: Long,
        extra: Map<String, Any> = emptyMap(),
    ) {
        client.index { request ->
            request.index(INDEX_NAME).id(id.toString()).refresh(Refresh.True).document(
                mapOf("id" to id, "brandName" to "회사 $id", "createdAt" to "2026-12-01T00:00:00") + extra,
            )
        }
    }

    private fun summary(
        id: Long,
        status: PostingStatus,
        closedDate: LocalDate?,
    ): JobSummary =
        mockk {
            every { this@mockk.id } returns id
            every { postingStatus } returns status
            every { this@mockk.closedDate } returns closedDate
        }

    private fun idsOf(status: PostingStatus?): List<Long> =
        JobSummaryOpenSearchQuery(client, mockk()).search(JobSummarySearchQuery(postingStatus = status)).items.map { it.id }

    private val incidents = mockk<IncidentWriteService>(relaxed = true)

    private fun initialize() {
        val backfill = JobSummaryPostingFieldsBackfill(client, summaryCommand)
        JobSummaryIndexInitializer(JobSummaryIndexManager(client), backfill, incidents).start()
        client.indices().refresh { it.index(INDEX_NAME) }
    }

    @Test
    @DisplayName("값이 없는 옛 문서만 DB 값으로 채우고 모집 중과 마감을 나눠 찾는다")
    fun fillsOldDocuments() {
        (1L..4L).forEach(::putDocument)
        putDocument(5, mapOf("postingStatus" to "CLOSED"))
        every { summaryCommand.findAllByIds(listOf(1L, 2L, 3L, 4L)) } returns
            listOf(
                summary(1, PostingStatus.OPEN, null),
                summary(2, PostingStatus.OPEN, today),
                summary(3, PostingStatus.OPEN, today.minusDays(1)),
                summary(4, PostingStatus.CLOSED, null),
            )

        initialize()

        assertThat(idsOf(PostingStatus.OPEN)).containsExactlyInAnyOrder(1, 2)
        assertThat(idsOf(PostingStatus.CLOSED)).containsExactlyInAnyOrder(3, 4, 5)
        assertThat(idsOf(null)).hasSize(5)

        initialize()
        verify(exactly = 1) { summaryCommand.findAllByIds(any()) }
    }

    @Test
    @DisplayName("채우기에 실패하면 장애로 남기고 다음 시작에 성공하면 닫는다")
    fun reportsFailedFill() {
        putDocument(1)
        every { summaryCommand.findAllByIds(any()) } throws IllegalStateException("db down")
        initialize()
        verify { incidents.raise(IncidentKind.SEARCH_INDEX_INIT_FAILED, any(), any()) }

        every { summaryCommand.findAllByIds(any()) } returns listOf(summary(1, PostingStatus.OPEN, null))
        initialize()
        verify { incidents.resolveAutomatically(IncidentKind.SEARCH_INDEX_INIT_FAILED) }
    }

    @Test
    @DisplayName("일부 문서만 채우지 못해도 장애로 남기고 나머지는 채운다")
    fun reportsPartlyFailedFill() {
        putDocument(1)
        putDocument(2)
        val broken = summary(99, PostingStatus.OPEN, null)
        every { summaryCommand.findAllByIds(any()) } returns listOf(broken, summary(2, PostingStatus.CLOSED, null))

        initialize()

        assertThat(idsOf(PostingStatus.CLOSED)).containsExactly(2)
        verify { incidents.raise(IncidentKind.SEARCH_INDEX_INIT_FAILED, any(), any()) }
        verify(exactly = 0) { incidents.resolveAutomatically(any()) }
    }

    @Test
    @DisplayName("장애 기록까지 실패해도 서버 시작을 막지 않는다")
    fun startsWhenReportFails() {
        every { incidents.resolveAutomatically(any()) } throws IllegalStateException("db down")

        assertThatCode { initialize() }.doesNotThrowAnyException()
    }

    @Test
    @DisplayName("새 메시지가 초기화보다 먼저 색인돼도 마감 공고를 가려낸다")
    fun filtersWhenDocumentCameFirst() {
        putDocument(1, mapOf("postingStatus" to "CLOSED"))
        putDocument(2, mapOf("postingStatus" to "OPEN", "closedDate" to today.minusDays(1).toString()))
        putDocument(3)
        every { summaryCommand.findAllByIds(listOf(3L)) } returns listOf(summary(3, PostingStatus.OPEN, null))

        initialize()

        assertThat(idsOf(PostingStatus.CLOSED)).containsExactlyInAnyOrder(1, 2)
        assertThat(idsOf(PostingStatus.OPEN)).containsExactly(3)
    }

    @Test
    @DisplayName("마감 여부 필드는 keyword 와 date 로 더해진다")
    fun addsMapping() {
        initialize()

        val properties =
            client
                .indices()
                .getMapping { it.index(INDEX_NAME) }
                .get(INDEX_NAME)!!
                .mappings()
                .properties()
        assertThat(properties["postingStatus"]!!.isKeyword).isTrue()
        assertThat(properties["closedDate"]!!.isDate).isTrue()
    }

    @Test
    @DisplayName("DB 에 없는 문서가 있어도 끝나고 나머지를 채운다")
    fun skipsOrphanDocument() {
        putDocument(1)
        putDocument(2)
        every { summaryCommand.findAllByIds(any()) } returns listOf(summary(2, PostingStatus.CLOSED, null))

        initialize()

        assertThat(idsOf(PostingStatus.CLOSED)).containsExactly(2)
        assertThat(idsOf(PostingStatus.OPEN)).containsExactly(1)
    }
}
