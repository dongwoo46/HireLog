package com.hirelog.api.job.application.crawl

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.brand.application.BrandWriteService
import com.hirelog.api.common.application.outbox.OutboxEventWriteService
import com.hirelog.api.common.config.QuerydslConfig
import com.hirelog.api.common.config.properties.LlmProperties
import com.hirelog.api.company.application.CompanyCandidateWriteService
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import com.hirelog.api.job.application.crawl.view.CrawlCandidateResult
import com.hirelog.api.job.application.intake.JdIntakePolicy
import com.hirelog.api.job.application.summary.JobSummaryFactory
import com.hirelog.api.job.application.summary.JobSummaryOutboxPublisher
import com.hirelog.api.job.application.summary.JobSummaryWriteService
import com.hirelog.api.job.application.summary.pipeline.PostLlmProcessor
import com.hirelog.api.job.application.summary.pipeline.RuleBasedJobSummarizer
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.relation.application.brandposition.BrandPositionWriteService
import com.hirelog.api.testinfra.PostgresJpaTestBase
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.AutoConfigurationPackage
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.ComponentScan
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DataJpaTest
@Import(CrawlCandidateStoreDbTest.StoreConfig::class)
@DisplayName("수집 공고 저장 DB 테스트")
class CrawlCandidateStoreDbTest : PostgresJpaTestBase() {
    @Configuration
    @EnableConfigurationProperties(LlmProperties::class)
    @AutoConfigurationPackage(basePackages = ["com.hirelog.api"])
    @ComponentScan(
        "com.hirelog.api.job.infra.persistence.jpa",
        "com.hirelog.api.brand.infra.persistence.jpa",
        "com.hirelog.api.brand.infrastructure.querydsl",
        "com.hirelog.api.position.infra.persistence.jpa",
        "com.hirelog.api.relation.infra.persistence",
        "com.hirelog.api.company.infra.persistence.jpa",
        "com.hirelog.api.common.infra.jpa",
        "com.hirelog.api.incident.infra.persistence.jpa",
    )
    @Import(
        QuerydslConfig::class,
        CrawlCandidateSubmitService::class,
        PostingRecheckApplyService::class,
        PostingContentReader::class,
        WantedPostingMapper::class,
        RuleBasedJobSummarizer::class,
        JdIntakePolicy::class,
        PostLlmProcessor::class,
        JobSummaryWriteService::class,
        JobSummaryFactory::class,
        JobSummaryOutboxPublisher::class,
        BrandWriteService::class,
        BrandPositionWriteService::class,
        CompanyCandidateWriteService::class,
        OutboxEventWriteService::class,
        IncidentWriteService::class,
        CrawlCandidateReadService::class,
    )
    class StoreConfig {
        @Bean
        fun objectMapper(): ObjectMapper = jacksonObjectMapper().registerModule(JavaTimeModule())

        @Bean
        fun meterRegistry(): MeterRegistry = SimpleMeterRegistry()
    }

    @Autowired
    private lateinit var service: CrawlCandidateSubmitService

    @Autowired
    private lateinit var candidates: CrawlCandidateCommand

    @Autowired
    private lateinit var logs: CrawlCandidateReadService

    @Autowired
    private lateinit var summaries: JobSummaryQuery

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var entityManager: EntityManager

    private val detail = javaClass.getResource("/crawl/wanted_detail.json")!!.readText()

    // 수집기(Python)와 같은 경로로 넣음
    private fun insert(
        jobId: Int,
        title: String,
        status: String = "PENDING",
        detail: String? = this.detail,
        postingId: Int = jobId,
    ): Long =
        jdbc.queryForObject(
            """
            INSERT INTO crawl_candidate (url, platform, brand_name, position_name, status, detail)
            VALUES (?, 'WANTED', '예시회사', ?, ?, ?::jsonb) RETURNING id
            """,
            Long::class.java,
            "https://www.wanted.co.kr/wd/$jobId",
            title,
            status,
            detail?.replace("\"id\": 404345", "\"id\": $postingId"),
        )!!

    private fun submit(id: Long): Boolean = service.submit(id).also { entityManager.flush() }

    private fun textsOf(sql: String): List<String> = jdbc.queryForList(sql, String::class.java)

    private fun countOf(table: String): Int = jdbc.queryForObject("SELECT count(*) FROM $table", Int::class.java)!!

    private fun statusOf(id: Long): String =
        jdbc.queryForObject("SELECT status FROM crawl_candidate WHERE id = ?", String::class.java, id)!!

    @Test
    @DisplayName("상세 원본이 채워진 PENDING 만 저장 대상이다")
    fun findsOnlyReadyCandidates() {
        val ready = insert(1, "백엔드 개발자")
        val withoutDetail = insert(2, "서버 개발자", detail = null)
        insert(3, "데이터 엔지니어", status = "BASELINE")
        insert(4, "PM", status = "EXCLUDED")

        assertThat(candidates.findPendingIds(100)).containsExactly(ready)
        assertThat(candidates.findPendingForSubmit(withoutDetail)).isNull()
    }

    @Test
    @DisplayName("공고 본문이 화면에 보이는 공고와 색인 이벤트로 저장된다")
    fun storesPosting() {
        val id = insert(1, "AI 전환 전략가 (Echo FDE)")

        assertThat(submit(id)).isTrue()

        val row = jdbc.queryForMap("SELECT * FROM job_summary WHERE source_url = 'https://www.wanted.co.kr/wd/1'")
        assertThat(row["brand_position_name"]).isEqualTo("AI 전환 전략가 (Echo FDE)")
        assertThat(row["position_name"]).isEqualTo("AX Consultant")
        assertThat(row["responsibilities"]).isEqualTo("주요 업무 1\n• 주요 업무 2")
        assertThat(row["career_years"]).isEqualTo("5년 이상")
        assertThat(row["benefits"]).isEqualTo("재택근무")
        val summaryId = (row["id"] as Number).toLong()
        assertThat(summaries.findDetailById(summaryId, null)?.benefits).isEqualTo("재택근무")
        assertThat(summaries.findDetailByIdAdmin(summaryId)?.benefits).isEqualTo("재택근무")
        assertThat(row["llm_provider"]).isEqualTo("NONE")
        assertThat(row["is_active"]).isEqualTo(true)
        assertThat(countOf("outbox_event")).isEqualTo(1)
        assertThat(statusOf(id)).isEqualTo("SUBMITTED")
    }

    @Test
    @DisplayName("마감일이 공고와 색인 이벤트에 들어가고, 지난 공고는 상세에서 마감으로 보인다")
    fun storesClosedDate() {
        submit(insert(1, "백엔드 개발자", detail = detail.replace("\"due_time\": null", "\"due_time\": \"2026-01-31\"")))

        val row = jdbc.queryForMap("SELECT id, posting_status, closed_date, closed_at FROM job_summary")
        assertThat(row["posting_status"]).isEqualTo("OPEN")
        assertThat(row["closed_date"].toString()).isEqualTo("2026-01-31")
        assertThat(row["closed_at"]).isNull()
        assertThat(textsOf("SELECT payload::text FROM outbox_event").single())
            .contains("closedDate", "2026-01-31", "postingStatus")
        val view = summaries.findDetailById((row["id"] as Number).toLong(), null)!!
        assertThat(view.closedDate).isEqualTo(LocalDate.of(2026, 1, 31))
        assertThat(view.closed).isTrue()
    }

    @Test
    @DisplayName("같은 회사와 직무에서 본문이 같고 제목만 다른 공고를 각자 제목으로 모두 저장한다")
    fun storesSameBodyWithDifferentTitles() {
        submit(insert(1, "백엔드 개발자 (결제)"))
        submit(insert(2, "백엔드 개발자 (정산)"))

        assertThat(textsOf("SELECT brand_position_name FROM job_summary"))
            .containsExactlyInAnyOrder("백엔드 개발자 (결제)", "백엔드 개발자 (정산)")
    }

    @Test
    @DisplayName("제목, 본문, 게시일이 모두 같은 공고는 한 번만 저장한다")
    fun skipsSamePosting() {
        submit(insert(1, "백엔드 개발자"))
        val second = insert(2, "백엔드 개발자")
        submit(second)

        assertThat(statusOf(second)).isEqualTo("DUPLICATE")
        assertThat(countOf("job_summary")).isEqualTo(1)
    }

    @Test
    @DisplayName("제목과 본문이 같아도 다른 날짜에 다시 올린 공고는 저장한다")
    fun storesRepostedPosting() {
        submit(insert(1, "백엔드 개발자"))
        val confirmTime = Regex("\"confirm_time\": *\"[^\"]*\"")
        assertThat(detail).containsPattern(confirmTime.pattern)
        val reposted =
            insert(
                2,
                "백엔드 개발자",
                detail = detail.replace(confirmTime, "\"confirm_time\": \"2027-01-05T09:00:00\""),
            )
        submit(reposted)

        assertThat(statusOf(reposted)).isEqualTo("SUBMITTED")
        assertThat(countOf("job_summary")).isEqualTo(2)
    }

    @Test
    @DisplayName("출처와 공고 ID 를 남기고, 주소가 달라도 공고 ID 가 같으면 한 번만 저장한다")
    fun keepsPostingId() {
        submit(insert(1, "백엔드 개발자"))
        val sameId = insert(2, "백엔드 개발자 (수정)", postingId = 1)
        submit(sameId)

        val snapshot = jdbc.queryForMap("SELECT platform, external_id FROM job_snapshot")
        assertThat(snapshot).containsEntry("platform", "WANTED").containsEntry("external_id", "1")
        assertThat(statusOf(sameId)).isEqualTo("DUPLICATE")
    }

    @Test
    @DisplayName("이어서 실패하면 장애를 남기고, 다른 공고부터 저장한 뒤 12시간 지나 다시 시도한다")
    fun recordsIncidentWithStatus() {
        val id = insert(1, "백엔드 개발자")

        repeat(3) { service.recordFailure(id, "boom") }
        entityManager.flush()

        assertThat(statusOf(id)).isEqualTo("PENDING")
        val other = insert(2, "서버 개발자")
        assertThat(candidates.findPendingIds(100)).containsExactly(other)
        jdbc.update("UPDATE crawl_candidate SET updated_at = updated_at - interval '13 hours' WHERE id = ?", id)
        assertThat(candidates.findPendingIds(100)).containsExactly(other, id)
        val incident = jdbc.queryForMap("SELECT * FROM system_incident")
        assertThat(incident["type"]).isEqualTo("POSTING_STORE_FAILED")
        assertThat(incident["message"].toString()).contains("예시회사", "백엔드 개발자")
    }

    @Test
    @DisplayName("직무를 모르는 공고도 미분류로 저장한다")
    fun storesUnknownPosition() {
        val id =
            insert(
                1,
                "신규 멤버 모집",
                detail =
                    detail
                        .replace("PM·PO", "기타")
                        .replace("서비스 기획자", "기타")
                        .replace("AX 컨설턴트", "기타"),
            )

        submit(id)

        assertThat(statusOf(id)).isEqualTo("SUBMITTED")
        assertThat(textsOf("SELECT position_name FROM job_summary")).containsExactly("UNKNOWN")
    }

    private fun titlesOf(result: CrawlCandidateResult?): List<String> = logs.findPage(result, 0, 20).items.map { it.positionName }

    @Test
    @DisplayName("공고별 수집 결과를 걸러 보고, 다시 시도 중인 공고도 실패로 보여준다")
    fun findsLogsByResult() {
        insert(1, "저장됨", "SUBMITTED")
        insert(2, "제외됨", "EXCLUDED", detail = null)
        insert(3, "내려감", "FAILED", detail = null)
        val retrying = insert(4, "다시 시도 중", "PENDING", detail = null)
        insert(5, "대기", "BASELINE", detail = null)
        insert(6, "중복", "DUPLICATE")
        jdbc.update("UPDATE crawl_candidate SET filter_reason = 'LOCATION' WHERE status = 'EXCLUDED'")
        jdbc.update("UPDATE crawl_candidate SET attempt_count = 2, last_error = 'timeout' WHERE id = ?", retrying)

        assertThat(titlesOf(CrawlCandidateResult.SAVED)).containsExactly("저장됨")
        assertThat(titlesOf(CrawlCandidateResult.FAILED)).containsExactlyInAnyOrder("내려감", "다시 시도 중")
        assertThat(titlesOf(CrawlCandidateResult.WAITING)).containsExactly("대기")
        assertThat(titlesOf(CrawlCandidateResult.DUPLICATE)).containsExactly("중복")
        assertThat(titlesOf(null)).hasSize(6)
        val excluded = logs.findPage(CrawlCandidateResult.EXCLUDED, 0, 20).items.single()
        assertThat(excluded.filterReason).isEqualTo("LOCATION")
        val failed = logs.findPage(CrawlCandidateResult.FAILED, 0, 20).items.single { it.id == retrying }
        assertThat(failed.result).isEqualTo(CrawlCandidateResult.FAILED)
        assertThat(failed.lastError).isEqualTo("timeout")
        assertThat(failed.attemptCount).isEqualTo(2)
    }

    @Test
    @DisplayName("최근에 처리한 공고부터 쪽을 나눠 보여준다")
    fun pagesLogsNewestFirst() {
        val ids = (1..3).map { insert(it, "공고 $it", "SUBMITTED") }
        ids.forEachIndexed { index, id ->
            jdbc.update("UPDATE crawl_candidate SET updated_at = now() - make_interval(hours => ?) WHERE id = ?", index, id)
        }

        val page = logs.findPage(null, 0, 2)

        assertThat(page.items.map { it.positionName }).containsExactly("공고 1", "공고 2")
        assertThat(page.totalElements).isEqualTo(3)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{"annual_from": 5, "annual_to": 100, "is_newbie": false, "is_expert": true}""",
            """{"annual_from": 0, "annual_to": 5, "is_newbie": true, "is_expert": true}""",
            """{"annual_from": 0, "annual_to": 0, "is_newbie": true, "is_expert": false}""",
            """{"annual_from": 7, "annual_to": 3, "is_newbie": false, "is_expert": true}""",
            """{"annual_from": null, "annual_to": 3, "is_newbie": false, "is_expert": true}""",
            """{"annual_from": 3, "annual_to": 7, "is_newbie": false, "is_expert": false}""",
        ],
    )
    @DisplayName("이미 저장한 공고를 채우는 마이그레이션이 새로 저장할 때와 같은 조건을 만든다")
    fun fillsConditionsLikeMapper(career: String) {
        val conditions = "SELECT min_years, max_years, location, is_remote FROM job_summary"
        submit(insert(1, "백엔드", detail = detail.replace(Regex("\"career\": \\{[^}]*}"), "\"career\": $career")))
        val stored = jdbc.queryForMap(conditions)
        assertThat(stored["location"]).isEqualTo("서울 서초구")

        jdbc.update("UPDATE job_summary SET min_years = NULL, max_years = NULL, location = NULL, is_remote = NULL")
        jdbc.execute(javaClass.getResource("/db/migration/V35__fill_job_summary_posting_conditions.sql")!!.readText())

        assertThat(jdbc.queryForMap(conditions)).isEqualTo(stored)
    }
}
