package com.hirelog.api.recommend

import com.hirelog.api.company.application.view.CompanyFeatureView
import com.hirelog.api.incident.application.PipelineRunWriteService
import com.hirelog.api.incident.application.port.PipelineRunQuery
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus
import com.hirelog.api.job.application.crawl.CrawlCandidateStoreDbTest
import com.hirelog.api.job.application.crawl.CrawlCandidateSubmitService
import com.hirelog.api.job.application.summary.query.JobJudgement
import com.hirelog.api.job.application.summary.query.JudgementBasis
import com.hirelog.api.recommend.application.feature.FeaturePosting
import com.hirelog.api.recommend.application.feature.RecommendFeature
import com.hirelog.api.recommend.application.feature.port.RecommendFeatureStore
import com.hirelog.api.recommend.application.profile.CareerProfileParser
import com.hirelog.api.recommend.application.profile.CareerProfileParserTest
import com.hirelog.api.recommend.application.profile.CareerProfileService
import com.hirelog.api.recommend.infra.persistence.jdbc.CareerProfileJdbcStore
import com.hirelog.api.recommend.infra.persistence.jdbc.RecommendFeatureJdbcStore
import com.hirelog.api.testinfra.PostgresJpaTestBase
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DataJpaTest
@Import(
    CrawlCandidateStoreDbTest.StoreConfig::class,
    CareerProfileJdbcStore::class,
    CareerProfileParser::class,
    CareerProfileService::class,
    RecommendFeatureJdbcStore::class,
    PipelineRunWriteService::class,
)
@DisplayName("추천 프로필, 재료, 실행 기록 DB 테스트")
class RecommendStoreDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var profiles: CareerProfileService

    @Autowired
    private lateinit var features: RecommendFeatureStore

    @Autowired
    private lateinit var runs: PipelineRunWriteService

    @Autowired
    private lateinit var runQuery: PipelineRunQuery

    @Autowired
    private lateinit var submitService: CrawlCandidateSubmitService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var entityManager: EntityManager

    private var jobId = 0L
    private var memberId = 0L

    @BeforeEach
    fun storePosting() {
        val candidateId =
            idOf(
                "INSERT INTO crawl_candidate (url, platform, brand_name, position_name, status, detail)" +
                    " VALUES ('https://www.wanted.co.kr/wd/1', 'WANTED', '예시회사', '백엔드 개발자', 'PENDING', ?::jsonb) RETURNING id",
                javaClass.getResource("/crawl/wanted_detail.json")!!.readText(),
            )
        submitService.submit(candidateId)
        entityManager.flush()
        jobId = idOf("SELECT id FROM job_summary")
        memberId =
            idOf(
                "INSERT INTO member (email, username, role, status, created_at, updated_at, version)" +
                    " VALUES ('a@example.com', 'a', 'USER', 'ACTIVE', now(), now(), 0) RETURNING id",
            )
    }

    private fun idOf(
        sql: String,
        vararg args: Any,
    ): Long = jdbc.queryForObject(sql, Long::class.java, *args)!!

    private fun feature(yearsGap: Int) =
        RecommendFeature(null, JobJudgement(listOf("Kotlin"), yearsGap, null, null, null, null), JudgementBasis(null, null))

    @Test
    @DisplayName("새 파일은 이전 값을 통째로 바꾸고, 조회에는 날짜만 나온다")
    fun replacesProfile() {
        assertThat(profiles.getStatus(memberId).createdOn).isNull()
        assertThat(features.findMemberIds()).isEmpty()

        profiles.save(memberId, CareerProfileParserTest.profileBytes())
        profiles.save(memberId, CareerProfileParserTest.profileBytes { it.put("createdOn", "2026-12-28") })

        assertThat(profiles.getStatus(memberId).createdOn).isEqualTo(LocalDate.of(2026, 12, 28))
        assertThat(features.findMemberIds()).containsExactly(memberId)
        val stored =
            jdbc.queryForMap(
                "SELECT octet_length(interest_work_vectors) AS size, topics ->> 0 AS topic FROM member_career_profile",
            )
        assertThat(stored["size"]).isEqualTo(3 * 384 * 2)
        assertThat(stored["topic"].toString()).contains("OWNERSHIP")
    }

    @Test
    @DisplayName("정지하거나 탈퇴한 회원은 계산하지 않는다")
    fun skipsInactiveMembers() {
        profiles.save(memberId, CareerProfileParserTest.profileBytes())

        for (status in listOf("SUSPENDED", "DELETED")) {
            jdbc.update("UPDATE member SET status = ?", status)
            assertThat(features.findMemberIds()).isEmpty()
        }
    }

    @Test
    @DisplayName("활성 공고를 읽고, 마감일이 지난 공고는 열리지 않은 것으로 본다")
    fun findsPostings() {
        jdbc.update("UPDATE job_summary SET tech_stack = 'Kotlin, Kafka', min_years = 3, max_years = NULL, closed_date = NULL")
        assertThat(features.findPostings()).containsExactly(FeaturePosting(jobId, listOf("Kotlin", "Kafka"), "OTHER", 3, null, true))

        jdbc.update("UPDATE job_summary SET tech_stack = NULL, closed_date = ?", LocalDate.now().minusDays(1))
        assertThat(features.findPostings().single().isOpen).isFalse()
        assertThat(features.findPostings().single().techStackParsed).isEmpty()

        jdbc.update("UPDATE job_summary SET is_active = FALSE")
        assertThat(features.findPostings()).isEmpty()
    }

    @Test
    @DisplayName("값이 같으면 계산 시각을 그대로 두고, 바뀐 공고만 센다")
    fun upsertsOnlyChanges() {
        assertThat(features.upsert(memberId, mapOf(jobId to feature(0)))).isEqualTo(1)
        jdbc.update("UPDATE recommend_feature SET computed_at = '2026-01-01'")
        assertThat(features.upsert(memberId, mapOf(jobId to feature(0)))).isZero()
        assertThat(features.upsert(memberId, mapOf(jobId to feature(-1)))).isEqualTo(1)

        val sql = "SELECT features #>> '{judgement,yearsGap}' AS gap, computed_at::date::text AS day FROM recommend_feature"
        val stored = jdbc.queryForMap(sql)
        assertThat(stored["gap"]).isEqualTo("-1")
        assertThat(stored["day"]).isNotEqualTo("2026-01-01")
    }

    @Test
    @DisplayName("수집기가 읽는 이름 그대로 저장한다")
    fun storesFieldNames() {
        features.upsert(memberId, mapOf(jobId to feature(0).copy(company = CompanyFeatureView(companyId = 5, isListed = true))))

        val names = jdbc.queryForList("SELECT jsonb_object_keys(features -> 'company') FROM recommend_feature", String::class.java)
        assertThat(names).contains("isListed", "isDisclosed", "isVenture", "averageSalary", "leaverPercent").doesNotContain("listed")
        assertThat(features.findCompanyIds(memberId)).isEqualTo(mapOf(jobId to 5L))
        features.upsert(memberId, mapOf(jobId to feature(0)))
        assertThat(features.findCompanyIds(memberId)).isEqualTo(mapOf(jobId to null))
    }

    @Test
    @DisplayName("재시작으로 끊긴 앞 실행은 다음 시작 때 실패로 닫는다")
    fun closesInterruptedRun() {
        val interrupted = runs.start(PipelineRun.RECOMMEND_FEATURE)
        jdbc.update("UPDATE pipeline_run SET started_at = started_at - interval '1 hour'")
        val other = runs.start("other-job")
        jdbc.update("UPDATE pipeline_run SET started_at = started_at - interval '1 hour' WHERE id = ?", other)
        val parallel = runs.start(PipelineRun.RECOMMEND_FEATURE)
        runs.start(PipelineRun.RECOMMEND_FEATURE)

        val statuses =
            jdbc
                .queryForList("SELECT id, status, finished_at IS NULL AS open FROM pipeline_run")
                .associate { it["id"] to (it["status"] to it["open"]) }
        assertThat(statuses[interrupted]).isEqualTo("FAILED" to false)
        assertThat(statuses[other]).isEqualTo("RUNNING" to true)
        assertThat(statuses[parallel]).isEqualTo("RUNNING" to true)
    }

    @Test
    @DisplayName("실행 기록을 시작하고 결과와 수치를 남긴다")
    fun recordsRun() {
        val runId = runs.start(PipelineRun.RECOMMEND_FEATURE)
        runs.finish(runId, PipelineRunStatus.SUCCEEDED, mapOf("changed" to 3))
        entityManager.clear()

        val run = runQuery.findLast(PipelineRun.RECOMMEND_FEATURE)!!
        assertThat(run.status).isEqualTo(PipelineRunStatus.SUCCEEDED)
        assertThat(run.finishedAt).isNotNull()
        assertThat(run.metrics).containsEntry("changed", 3)
    }
}
