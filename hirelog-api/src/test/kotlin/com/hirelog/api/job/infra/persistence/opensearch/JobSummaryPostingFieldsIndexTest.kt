package com.hirelog.api.job.infra.persistence.opensearch

import com.hirelog.api.common.infra.opensearch.OpenSearchConfig
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.job.application.summary.payload.JobSummaryOutboxPayload.Companion.INDEX_VERSION
import com.hirelog.api.job.application.summary.port.JobSummaryCommand
import com.hirelog.api.job.application.summary.query.DeadlineFilter
import com.hirelog.api.job.application.summary.query.JobRegion
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.job.domain.model.JobSummary
import com.hirelog.api.job.domain.model.PostingConditions
import com.hirelog.api.job.domain.type.JobGroup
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
import java.time.LocalDateTime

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
            every { conditions } returns PostingConditions(minYears = 3, location = "서울 서초구", isRemote = true)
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
        putDocument(5, mapOf("postingStatus" to "CLOSED", "indexVersion" to INDEX_VERSION))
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
        putDocument(1, mapOf("postingStatus" to "CLOSED", "indexVersion" to INDEX_VERSION))
        putDocument(
            2,
            mapOf("postingStatus" to "OPEN", "closedDate" to today.minusDays(1).toString(), "indexVersion" to INDEX_VERSION),
        )
        putDocument(3)
        every { summaryCommand.findAllByIds(listOf(3L)) } returns listOf(summary(3, PostingStatus.OPEN, null))

        initialize()

        assertThat(idsOf(PostingStatus.CLOSED)).containsExactlyInAnyOrder(1, 2)
        assertThat(idsOf(PostingStatus.OPEN)).containsExactly(3)
    }

    // nori 없는 이미지라 본문 필드는 기본 분석기. 이름 필드의 keyword 하위 필드만 운영 매핑과 같게 둠
    private fun createNameIndex() {
        client.indices().delete { it.index(INDEX_NAME) }
        client.indices().create { request ->
            request.index(INDEX_NAME).mappings { m ->
                listOf("brandName", "companyName", "positionName", "brandPositionName").forEach { name ->
                    m.properties(name) { p -> p.text { t -> t.fields("keyword") { f -> f.keyword { it } } } }
                }
                m.properties("id") { p -> p.long_ { it } }.properties("createdAt") { p -> p.date { it } }
            }
        }
    }

    @Test
    @DisplayName("회사명과 직무명의 일부 글자로 찾고 이름 일치가 본문 일치보다 위에 온다")
    fun searchesByPartialName() {
        createNameIndex()
        putDocument(1, mapOf("brandName" to "카카오페이", "positionName" to "Backend Engineer"))
        putDocument(2, mapOf("brandName" to "다른 곳", "summaryText" to "카카오"))

        fun ids(keyword: String) =
            find(JobSummarySearchQuery(keyword = keyword, sortBy = JobSummarySearchQuery.SortBy.RELEVANCE)).items.map { it.id }

        assertThat(ids("카카오")).containsExactly(1, 2)
        assertThat(ids("카오 페")).containsExactly(1)
        assertThat(ids("back")).containsExactly(1)
        assertThat(ids("*")).isEmpty()
        assertThat(ids("a".repeat(1000))).isEmpty()
    }

    @Test
    @DisplayName("조건에 맞는 번호를 모두 준다")
    fun findsIds() {
        (1L..3L).forEach(::putDocument)
        putDocument(4, mapOf("postingStatus" to "CLOSED"))
        val searchQuery = JobSummaryOpenSearchQuery(client, mockk())

        assertThat(searchQuery.findIds(JobSummarySearchQuery(size = 1))).containsExactly(4, 3, 2, 1)
        val open = JobSummarySearchQuery(postingStatus = PostingStatus.OPEN, postingIds = PostingIdFilter(exclude = setOf(2L)))
        assertThat(searchQuery.findIds(open)).containsExactly(3, 1)
        assertThat(searchQuery.findIds(JobSummarySearchQuery(postingIds = PostingIdFilter(include = emptySet())))).isEmpty()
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
        assertThat(properties["minYears"]!!.isInteger).isTrue()
        assertThat(properties["location"]!!.isKeyword).isTrue()
        assertThat(properties["isRemote"]!!.isBoolean).isTrue()
    }

    private fun find(query: JobSummarySearchQuery) = JobSummaryOpenSearchQuery(client, mockk()).search(query)

    @Test
    @DisplayName("연차, 지역, 원격, 마감 임박, 기술 겹침으로 실제 색인에서 찾는다")
    fun searchesByConditions() {
        initialize()
        val soon = today.plusDays(2).toString()
        putDocument(1, mapOf("minYears" to 3, "maxYears" to 7, "location" to "서울 강남구", "closedDate" to soon))
        putDocument(2, mapOf("minYears" to 5, "location" to "경기 성남시", "isRemote" to true, "closedDate" to today.plusDays(9).toString()))
        putDocument(3, mapOf("closedDate" to today.minusDays(1).toString()))
        putDocument(4)

        fun ids(query: JobSummarySearchQuery) = find(query).items.map { it.id }

        assertThat(ids(JobSummarySearchQuery(years = 3..3))).containsExactlyInAnyOrder(1, 3, 4)
        assertThat(ids(JobSummarySearchQuery(years = 8..8))).containsExactlyInAnyOrder(2, 3, 4)
        assertThat(ids(JobSummarySearchQuery(memberYears = 8..8))).containsExactlyInAnyOrder(2, 3, 4)
        assertThat(ids(JobSummarySearchQuery(memberYears = IntRange.EMPTY))).isEmpty()
        assertThat(ids(JobSummarySearchQuery(regions = listOf(JobRegion.SEOUL)))).containsExactly(1)
        assertThat(ids(JobSummarySearchQuery(regions = listOf(JobRegion.SEOUL, JobRegion.REMOTE)))).containsExactlyInAnyOrder(1, 2)
        assertThat(ids(JobSummarySearchQuery(deadline = DeadlineFilter.WITHIN_7_DAYS))).containsExactly(1)
        assertThat(ids(JobSummarySearchQuery(deadline = DeadlineFilter.OPEN_ENDED))).containsExactly(4)
        assertThat(ids(JobSummarySearchQuery(postingIds = PostingIdFilter(setOf(1, 2, 3), setOf(2))))).containsExactlyInAnyOrder(1, 3)
    }

    @Test
    @DisplayName("6년 이상은 7년 넘게 요구하는 공고도 찾고, 내 기술이 없으면 겹치는 공고도 없다")
    fun searchesByOpenYearsAndSkills() {
        initialize()
        putDocument(1, mapOf("minYears" to 3, "maxYears" to 5, "techStackParsed" to listOf("Kotlin", "Kafka", "Redis")))
        putDocument(2, mapOf("minYears" to 7))
        putDocument(3, mapOf("minYears" to 10, "maxYears" to 15, "techStackParsed" to listOf("Kotlin", "Kafka")))

        assertThat(find(JobSummarySearchQuery(years = 6..Int.MAX_VALUE)).items.map { it.id }).containsExactlyInAnyOrder(2, 3)
        assertThat(find(JobSummarySearchQuery(skills = listOf("Kotlin", "Kafka", "Redis"))).items.map { it.id }).containsExactly(1)
        assertThat(find(JobSummarySearchQuery(skills = emptyList())).items).isEmpty()
    }

    @Test
    @DisplayName("공고 번호가 terms 한도보다 많아도 찾는다")
    fun searchesByManyIds() {
        initialize()
        putDocument(1)
        putDocument(70_000)
        val many = (2L..70_000L).toSet()

        assertThat(find(JobSummarySearchQuery(postingIds = PostingIdFilter(include = many))).items.map { it.id }).containsExactly(70_000)
        assertThat(find(JobSummarySearchQuery(postingIds = PostingIdFilter(exclude = many))).items.map { it.id }).containsExactly(1)
    }

    private val fullCard =
        mapOf(
            "brandPositionName" to "결제 백엔드",
            "positionCategoryName" to "IT / Software",
            "careerType" to "EXPERIENCED",
            "companyDomain" to "FINTECH",
            "companySize" to "STARTUP",
            "summaryText" to "요약",
            "techStackParsed" to listOf("Kotlin"),
            "positionName" to "Backend Engineer",
            "careerYears" to "3년 이상",
            "minYears" to 3,
            "maxYears" to 7,
            "location" to "서울",
            "isRemote" to true,
            "responsibilities" to "- 결제 설계",
            "requiredQualifications" to "- Kotlin 3년",
            "postingStatus" to "CLOSED",
            "closedDate" to "2026-12-31",
        )

    // 문서의 값과 이름이 같은 카드 값. 나머지는 변환돼 따로 확인
    private val sameNamed =
        fullCard.keys - setOf("responsibilities", "requiredQualifications", "postingStatus", "closedDate")

    @Test
    @DisplayName("읽는 필드를 줄여도 카드 값은 빠지지 않는다")
    fun keepsEveryCardField() {
        initialize()
        putDocument(1, fullCard)

        val item = find(JobSummarySearchQuery()).items.single()

        sameNamed.forEach { assertThat(item).describedAs(it).hasFieldOrPropertyWithValue(it, fullCard[it]) }
        assertThat(item.brandName).isEqualTo("회사 1")
        assertThat(item.responsibilityLines).containsExactly("결제 설계")
        assertThat(item.requirementLines).containsExactly("Kotlin 3년")
        assertThat(item.createdAt).isEqualTo(LocalDateTime.of(2026, 12, 1, 0, 0))
        assertThat(item.postingStatus).isEqualTo(PostingStatus.CLOSED)
        assertThat(item.closedDate).isEqualTo(LocalDate.of(2026, 12, 31))
    }

    @Test
    @DisplayName("기술 후보는 여러 공고에 나온 것부터 준다")
    fun ordersTechStacksByFrequency() {
        initialize()
        putDocument(1, mapOf("techStackParsed" to listOf("Kotlin", "Kafka")))
        putDocument(2, mapOf("techStackParsed" to listOf("Kafka")))
        putDocument(3, mapOf("techStackParsed" to listOf("COBOL"), "createdAt" to "2026-12-02T00:00:00"))

        assertThat(JobSummaryOpenSearchQuery(client, mockk()).searchTechStacks(null, 10).first()).isEqualTo("Kafka")
    }

    @Test
    @DisplayName("직무는 이름이 똑같은 것만, 직군은 개발과 기획을 나눠 찾는다")
    fun searchesByPosition() {
        initialize()
        putDocument(1, mapOf("positionName" to "Backend Engineer", "positionCategoryName" to "IT / Software"))
        putDocument(2, mapOf("positionName" to "Data Engineer", "positionCategoryName" to "Data / AI"))
        putDocument(3, mapOf("positionName" to "Product Manager", "positionCategoryName" to "Product / Planning"))
        putDocument(4, mapOf("positionName" to "Solutions Engineer", "positionCategoryName" to "IT Planning / Support"))
        putDocument(5, mapOf("positionName" to "UNKNOWN", "positionCategoryName" to "UNKNOWN"))

        fun ids(query: JobSummarySearchQuery) = find(query).items.map { it.id }

        assertThat(ids(JobSummarySearchQuery(positionNames = listOf("Backend Engineer")))).containsExactly(1)
        assertThat(ids(JobSummarySearchQuery(jobGroup = JobGroup.DEVELOPMENT))).containsExactlyInAnyOrder(1, 2, 4)
        assertThat(ids(JobSummarySearchQuery(jobGroup = JobGroup.PLANNING))).containsExactly(3)
        assertThat(ids(JobSummarySearchQuery(jobGroup = JobGroup.PLANNING, positionNames = listOf("Data Engineer")))).isEmpty()
    }

    @Test
    @DisplayName("마감 임박순은 지나지 않은 공고를 가까운 순서로, 쪽을 넘겨도 겹치지 않게 준다")
    fun sortsByDeadline() {
        initialize()
        listOf(5L, 1L, 1L, -1L).forEachIndexed { index, days ->
            putDocument(index + 1L, mapOf("closedDate" to today.plusDays(days).toString()))
        }
        putDocument(5)
        val query = JobSummarySearchQuery(sortBy = JobSummarySearchQuery.SortBy.DEADLINE_ASC, size = 2)

        val first = find(query)
        val second = find(query.copy(cursor = first.nextCursor))

        assertThat(first.items.map { it.id }).containsExactly(3, 2)
        assertThat(second.items.map { it.id }).containsExactly(1)
        assertThat(second.hasNext).isFalse()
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
