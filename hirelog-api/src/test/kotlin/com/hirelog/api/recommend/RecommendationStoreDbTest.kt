package com.hirelog.api.recommend

import com.hirelog.api.job.application.crawl.CrawlCandidateStoreDbTest
import com.hirelog.api.job.application.crawl.CrawlCandidateSubmitService
import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.recommend.domain.LearnedTaste
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendWeights
import com.hirelog.api.recommend.infra.persistence.jdbc.RecommendationJdbcStore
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
import java.time.LocalDateTime

@DataJpaTest
@Import(CrawlCandidateStoreDbTest.StoreConfig::class, RecommendationJdbcStore::class)
@DisplayName("추천 점수와 비중 DB 테스트")
class RecommendationStoreDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var store: RecommendationJdbcStore

    @Autowired
    private lateinit var submitService: CrawlCandidateSubmitService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var entityManager: EntityManager

    private val first = LocalDateTime.of(2026, 12, 27, 7, 40, 0, 123_456_000)
    private var jobId = 0L
    private var memberId = 0L

    private fun idOf(
        sql: String,
        vararg args: Any,
    ): Long = jdbc.queryForObject(sql, Long::class.java, *args)!!

    private fun memberOf(name: String) =
        idOf(
            "INSERT INTO member (email, username, role, status, created_at, updated_at, version)" +
                " VALUES (?, ?, 'USER', 'ACTIVE', now(), now(), 0) RETURNING id",
            "$name@example.com",
            name,
        )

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
        memberId = memberOf("a")
    }

    private fun score(
        growth: Double,
        at: LocalDateTime,
        owner: Long = memberId,
    ) = jdbc.update(
        "INSERT INTO recommend_prediction (member_id, job_summary_id, scorer, scores, evidence, readiness, computed_at)" +
            " VALUES (?, ?, 'start-1', ?::jsonb, '{\"GROWTH\": {\"topics\": [\"CONSISTENCY\"]}}', '{\"isReady\": true}', ?)",
        owner,
        jobId,
        "{\"GROWTH\": $growth}",
        at,
    )

    private fun growthAt(asOf: LocalDateTime) =
        store
            .findScores(memberId, asOf)
            .singleOrNull()
            ?.scores
            ?.get(RecommendCategory.GROWTH)

    @Test
    @DisplayName("그 시각까지의 마지막 점수를 읽고, 다른 회원의 점수는 읽지 않는다")
    fun readsScoresAsOf() {
        assertThat(store.findLatestTime(memberId)).isNull()
        score(0.2, first)
        score(0.9, first.plusHours(1))
        score(0.5, first.plusHours(2), memberOf("b"))

        assertThat(store.findLatestTime(memberId)).isEqualTo(first.plusHours(1))
        assertThat(growthAt(first.minusNanos(1000))).isNull()
        assertThat(growthAt(first)).isEqualTo(0.2)
        assertThat(growthAt(first.plusHours(3))).isEqualTo(0.9)
    }

    @Test
    @DisplayName("직군과 열린 공고인지를 함께 읽고 내린 공고는 뺀다")
    fun readsPosting() {
        score(0.2, first)
        jdbc.update("UPDATE job_summary SET position_category_name = 'Product / Planning', closed_date = NULL")

        val prediction = store.findScores(memberId, first).single()
        assertThat(prediction.jobGroup).isEqualTo(JobGroup.PLANNING)
        assertThat(prediction.isOpen).isTrue()

        jdbc.update("UPDATE job_summary SET position_category_name = 'HR', closed_date = ?", LocalDate.now().minusDays(1))
        assertThat(store.findScores(memberId, first).single().isOpen).isFalse()
        assertThat(store.findScores(memberId, first).single().jobGroup).isNull()
        jdbc.update("UPDATE job_summary SET is_active = FALSE")
        assertThat(store.findScores(memberId, first)).isEmpty()
    }

    @Test
    @DisplayName("연차가 많이 모자란 공고인지를 마지막 점수와 함께 읽는다")
    fun readsShortYears() {
        score(0.2, first)
        assertThat(store.findScores(memberId, first).single().isShortOfYears).isFalse()

        jdbc.update("UPDATE recommend_prediction SET readiness = '{\"isReady\": false, \"shortYears\": 3}'")
        assertThat(store.findScores(memberId, first).single().isShortOfYears).isTrue()
    }

    @Test
    @DisplayName("근거는 고른 공고만 그 시각까지의 마지막 것을 읽고, 다른 회원의 것은 읽지 않는다")
    fun readsReasons() {
        score(0.2, first)
        jdbc.update("UPDATE recommend_prediction SET evidence = '{}'")
        score(0.9, first.plusHours(1))

        val reason = store.findReasons(memberId, first.plusHours(1), listOf(jobId, 999)).getValue(jobId)
        assertThat(reason.evidence[RecommendCategory.GROWTH]).isEqualTo(mapOf("topics" to listOf("CONSISTENCY")))
        assertThat(reason.readiness).containsEntry("isReady", true)
        assertThat(store.findReasons(memberId, first, listOf(jobId)).getValue(jobId).evidence).isEmpty()
        assertThat(store.findReasons(memberId, first, listOf(999))).isEmpty()
        assertThat(store.findReasons(memberOf("b"), first, listOf(jobId))).isEmpty()
    }

    private fun taste(
        status: String,
        at: LocalDateTime,
        validation: String = "{}",
        owner: Long = memberId,
    ) = jdbc.update(
        "INSERT INTO recommend_model (kind, member_id, status, parameters, validation, sample_count, created_at)" +
            " VALUES ('TASTE', ?, ?, ?::jsonb, ?::jsonb, 31, ?)",
        owner,
        status,
        "{\"signals\": \"a\", \"weightShifts\": {\"PAY\": 0.1}, \"intercept\": 3.2, \"slope\": 7.5}",
        validation,
        at,
    )

    @Test
    @DisplayName("배운 취향은 그 시각까지의 마지막 것을 읽고, 다른 회원과 연봉 모델은 읽지 않는다")
    fun readsTaste() {
        jdbc.update(
            "INSERT INTO recommend_model (kind, status, parameters, validation, sample_count, created_at)" +
                " VALUES ('SALARY', 'ACTIVE', '{}', '{}', 60, ?)",
            first.plusHours(9),
        )
        taste("ACTIVE", first.plusHours(5), owner = memberOf("b"))
        assertThat(store.findLatestTime(memberId)).isNull()
        val accuracy = { error: Double -> "{\"error\": $error, \"rankCorrelation\": 0.4, \"goodShare\": 0.3}" }
        val even = "{\"ratings\": 9, \"learned\": ${accuracy(0.7)}, \"start\": ${accuracy(0.8)}}"
        taste("RETIRED", first)
        taste("CANDIDATE", first.plusHours(1), "{\"learned\": ${accuracy(0.9)}, \"start\": ${accuracy(0.6)}, \"even\": $even}")

        assertThat(store.findLatestTime(memberId)).isEqualTo(first.plusHours(1))
        assertThat(store.findTaste(memberId, first.minusHours(1))).isNull()
        assertThat(store.findTaste(memberId, first)).isEqualTo(LearnedTaste(31, true, mapOf(RecommendCategory.PAY to 0.1), 3.2, 7.5, null))
        val reverted = store.findTaste(memberId, first.plusHours(2))!!
        assertThat(reverted.isUsed).isFalse()
        assertThat(reverted.check!!.learned.error).isEqualTo(0.9)
        assertThat(
            reverted.check!!
                .even!!
                .start.error,
        ).isEqualTo(0.8)
        taste("ACTIVE", first.plusHours(2), "{\"learned\": ${accuracy(0.5)}, \"start\": ${accuracy(0.6)}, \"even\": null}")
        assertThat(store.findTaste(memberId, first.plusHours(2))!!.check!!.even).isNull()
    }

    @Test
    @DisplayName("비중은 회원마다 하나만 두고 새로 저장하면 바꾼다")
    fun savesWeights() {
        assertThat(store.findWeights(memberId)).isNull()
        val changed = RecommendWeights(RecommendWeights.DEFAULT.values + (RecommendCategory.PAY to 40))

        store.saveWeights(memberId, RecommendWeights.DEFAULT)
        store.saveWeights(memberId, changed)

        assertThat(store.findWeights(memberId)).isEqualTo(changed)
    }
}
