package com.hirelog.api.job.application.summary

import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.job.application.crawl.CrawlCandidateStoreDbTest
import com.hirelog.api.job.application.crawl.CrawlCandidateSubmitService
import com.hirelog.api.testinfra.PostgresJpaTestBase
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate

@DataJpaTest
@Import(CrawlCandidateStoreDbTest.StoreConfig::class, JobPositionCorrectionService::class)
@DisplayName("직무 고치기 DB 테스트")
class JobPositionCorrectionDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var service: JobPositionCorrectionService

    @Autowired
    private lateinit var submitService: CrawlCandidateSubmitService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var entityManager: EntityManager

    private var summaryId = 0L
    private var memberId = 0L

    @BeforeEach
    fun storePosting() {
        val detail = javaClass.getResource("/crawl/wanted_detail.json")!!.readText()
        val candidateId =
            idOf(
                "INSERT INTO crawl_candidate (url, platform, brand_name, position_name, status, detail)" +
                    " VALUES ('https://www.wanted.co.kr/wd/1', 'WANTED', '예시회사', 'AI 전환 전략가', 'PENDING', ?::jsonb) RETURNING id",
                detail,
            )
        submitService.submit(candidateId)
        entityManager.flush()
        summaryId = idOf("SELECT id FROM job_summary")
        memberId =
            idOf(
                "INSERT INTO member (email, username, role, status, created_at, updated_at, version)" +
                    " VALUES ('a@example.com', 'admin', 'ADMIN', 'ACTIVE', now(), now(), 0) RETURNING id",
            )
        jdbc.update("DELETE FROM outbox_event")
        entityManager.clear()
    }

    private fun idOf(
        sql: String,
        vararg args: Any,
    ): Long = jdbc.queryForObject(sql, Long::class.java, *args)!!

    private fun positionId(name: String): Long = idOf("SELECT id FROM position WHERE name = ?", name)

    private fun correct(positionId: Long) {
        service.correct(summaryId, positionId, memberId)
        entityManager.flush()
        entityManager.clear()
    }

    @Test
    @DisplayName("공고, 저장한 회원의 사본, 이력, 색인 이벤트가 함께 바뀐다")
    fun changesEverywhere() {
        jdbc.update(
            "INSERT INTO member_job_summary (member_id, job_summary_id, brand_name, position_name, brand_position_name," +
                " position_category_name, save_type, created_at, updated_at)" +
                " VALUES (?, ?, '예시회사', 'AX Consultant', 'AI 전환 전략가', 'x', 'SAVED', now(), now())",
            memberId,
            summaryId,
        )
        val before = positionId("AX Consultant")
        val backend = positionId("Backend Engineer")

        correct(backend)

        val row = jdbc.queryForMap("SELECT * FROM job_summary WHERE id = ?", summaryId)
        assertThat(row["position_id"]).isEqualTo(backend)
        assertThat(row["position_name"]).isEqualTo("Backend Engineer")
        assertThat(row["brand_position_name"]).isEqualTo("AI 전환 전략가")
        assertThat(row["position_category_name"]).isEqualTo(
            jdbc.queryForObject("SELECT name FROM position_category WHERE id = ?", String::class.java, row["position_category_id"]),
        )
        assertThat(idOf("SELECT position_id FROM brand_position WHERE id = ?", row["brand_position_id"]!!)).isEqualTo(backend)

        val copy = jdbc.queryForMap("SELECT position_name, position_category_name FROM member_job_summary")
        assertThat(copy["position_name"]).isEqualTo("Backend Engineer")
        assertThat(copy["position_category_name"]).isEqualTo(row["position_category_name"])

        val history = jdbc.queryForMap("SELECT * FROM job_position_correction")
        assertThat(history["from_position_id"]).isEqualTo(before)
        assertThat(history["to_position_id"]).isEqualTo(backend)
        assertThat(history["corrected_by"]).isEqualTo(memberId)
        assertThat(jdbc.queryForObject("SELECT payload::text FROM outbox_event", String::class.java)).contains("Backend Engineer")
    }

    @Test
    @DisplayName("고칠 때마다 이력을 더하고, 같은 직무로 고치면 아무것도 남기지 않는다")
    fun appendsHistory() {
        correct(positionId("Backend Engineer"))
        correct(positionId("Data Engineer"))
        correct(positionId("Data Engineer"))

        assertThat(idOf("SELECT count(*) FROM job_position_correction")).isEqualTo(2)
        assertThat(idOf("SELECT count(*) FROM outbox_event")).isEqualTo(2)
    }

    @Test
    @DisplayName("숨긴 공고를 고쳐도 검색 색인에 다시 넣지 않는다")
    fun keepsHiddenPostingOutOfIndex() {
        jdbc.update("UPDATE job_summary SET is_active = false")
        entityManager.clear()

        correct(positionId("Backend Engineer"))

        assertThat(idOf("SELECT count(*) FROM job_position_correction")).isEqualTo(1)
        assertThat(idOf("SELECT count(*) FROM outbox_event")).isEqualTo(0)
    }

    @Test
    @DisplayName("없는 공고나 직무, 쓰지 않는 직무로는 고칠 수 없다")
    fun rejectsInvalidTarget() {
        val backend = positionId("Backend Engineer")
        assertThatThrownBy { service.correct(999_999, backend, memberId) }.isInstanceOf(EntityNotFoundException::class.java)
        assertThatThrownBy { service.correct(summaryId, 999_999, memberId) }.isInstanceOf(EntityNotFoundException::class.java)
        jdbc.update("UPDATE position SET status = 'INACTIVE' WHERE id = ?", backend)
        assertThatThrownBy { service.correct(summaryId, backend, memberId) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
