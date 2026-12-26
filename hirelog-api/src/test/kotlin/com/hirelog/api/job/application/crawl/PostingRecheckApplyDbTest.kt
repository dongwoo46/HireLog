package com.hirelog.api.job.application.crawl

import com.hirelog.api.testinfra.PostgresJpaTestBase
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate

@DataJpaTest
@Import(CrawlCandidateStoreDbTest.StoreConfig::class)
@DisplayName("재확인한 공고 반영 DB 테스트")
class PostingRecheckApplyDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var submitService: CrawlCandidateSubmitService

    @Autowired
    private lateinit var service: PostingRecheckApplyService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var entityManager: EntityManager

    private val detail = javaClass.getResource("/crawl/wanted_detail.json")!!.readText()

    private fun storePosting(): Long {
        val candidateId =
            jdbc.queryForObject(
                """
                INSERT INTO crawl_candidate (url, platform, brand_name, position_name, status, detail)
                VALUES (?, 'WANTED', '예시회사', '백엔드 개발자', 'PENDING', ?::jsonb) RETURNING id
                """,
                Long::class.java,
                URL,
                detail,
            )!!
        submitService.submit(candidateId)
        entityManager.flush()
        entityManager.clear()
        return jdbc.queryForObject("SELECT id FROM job_snapshot WHERE source_url = ?", Long::class.java, URL)!!
    }

    // 수집기(Python)가 쓰는 것과 같은 칸
    private fun recheck(
        snapshotId: Long,
        newDetail: String? = null,
        closed: Boolean = false,
    ) {
        if (newDetail != null) {
            jdbc.update("UPDATE crawl_candidate SET detail = ?::jsonb WHERE url = ?", newDetail, URL)
            jdbc.update("UPDATE job_snapshot SET content_changed_at = now() WHERE id = ?", snapshotId)
        }
        if (closed) jdbc.update("UPDATE job_snapshot SET source_closed_at = now() WHERE id = ?", snapshotId)
        jdbc.update("UPDATE job_snapshot SET apply_requested_at = now() WHERE id = ?", snapshotId)
    }

    private fun apply(snapshotId: Long): Boolean =
        service.apply(snapshotId).also {
            entityManager.flush()
            entityManager.clear()
        }

    private fun summary(): Map<String, Any?> = jdbc.queryForMap("SELECT * FROM job_summary WHERE source_url = ?", URL)

    private fun eventCount(): Int = jdbc.queryForObject("SELECT count(*) FROM outbox_event", Int::class.java)!!

    @Test
    @DisplayName("바뀐 본문을 공고에 반영하고 색인 이벤트와 변경 날짜를 남긴다")
    fun appliesChangedBody() {
        val snapshotId = storePosting()
        recheck(snapshotId, newDetail = detail.replace("재택근무", "주 4일 근무"))

        assertThat(apply(snapshotId)).isTrue()

        assertThat(summary()["benefits"]).isEqualTo("주 4일 근무")
        assertThat(summary()["content_changed_at"]).isNotNull()
        assertThat(summary()["posting_status"]).isEqualTo("OPEN")
        assertThat(eventCount()).isEqualTo(2)
        assertThat(apply(snapshotId)).isFalse()
    }

    @Test
    @DisplayName("본문이 그대로면 변경 날짜도 색인 이벤트도 남기지 않는다")
    fun ignoresSameBody() {
        val snapshotId = storePosting()
        recheck(snapshotId, newDetail = detail)

        assertThat(apply(snapshotId)).isTrue()

        assertThat(summary()["content_changed_at"]).isNull()
        assertThat(eventCount()).isEqualTo(1)
    }

    @Test
    @DisplayName("마감이 확인된 공고는 마감으로 바꾸고 색인한다")
    fun closesPosting() {
        val snapshotId = storePosting()
        recheck(snapshotId, closed = true)

        apply(snapshotId)

        assertThat(summary()["posting_status"]).isEqualTo("CLOSED")
        assertThat(summary()["closed_at"]).isNotNull()
        assertThat(summary()["content_changed_at"]).isNull()
        assertThat(eventCount()).isEqualTo(2)
    }

    @Test
    @DisplayName("본문을 읽을 수 없는 공고도 마감은 반영하고 요청은 맨 뒤로 미룬다")
    fun closesPostingWithBrokenBody() {
        val snapshotId = storePosting()
        recheck(snapshotId, newDetail = "{}", closed = true)
        jdbc.update("UPDATE job_snapshot SET apply_requested_at = '2026-01-01' WHERE id = ?", snapshotId)

        assertThatThrownBy { service.apply(snapshotId) }.isInstanceOf(IllegalArgumentException::class.java)
        entityManager.clear()
        service.closeAndPostpone(snapshotId)
        entityManager.flush()

        assertThat(summary()["posting_status"]).isEqualTo("CLOSED")
        assertThat(eventCount()).isEqualTo(2)
        assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM job_snapshot WHERE apply_requested_at > '2026-01-02'",
                Int::class.java,
            ),
        ).isEqualTo(1)
    }

    @Test
    @DisplayName("변경 날짜는 반영한 때가 아니라 수집기가 확인한 때다")
    fun keepsConfirmedTime() {
        val snapshotId = storePosting()
        recheck(snapshotId, newDetail = detail.replace("재택근무", "주 4일 근무"))
        jdbc.update("UPDATE job_snapshot SET content_changed_at = '2026-12-01 23:55' WHERE id = ?", snapshotId)

        apply(snapshotId)

        assertThat(summary()["content_changed_at"].toString()).startsWith("2026-12-01 23:55")
    }

    @Test
    @DisplayName("새 마감일을 읽을 수 없으면 알던 마감일을 지우지 않는다")
    fun keepsKnownClosedDate() {
        val snapshotId = storePosting()
        jdbc.update("UPDATE job_summary SET closed_date = '2027-03-31'")
        recheck(snapshotId, newDetail = detail.replace("\"due_time\": null", "\"due_time\": \"채용 시\""))

        apply(snapshotId)

        assertThat(summary()["closed_date"].toString()).isEqualTo("2027-03-31")
    }

    @Test
    @DisplayName("숨긴 공고는 고쳐도 색인하지 않는다")
    fun doesNotIndexHiddenPosting() {
        val snapshotId = storePosting()
        jdbc.update("UPDATE job_summary SET is_active = false")
        recheck(snapshotId, closed = true)

        apply(snapshotId)

        assertThat(summary()["posting_status"]).isEqualTo("CLOSED")
        assertThat(eventCount()).isEqualTo(1)
    }

    @Test
    @DisplayName("반영 요청이 있는 공고만 대상이다")
    fun findsRequestedOnly() {
        val snapshotId = storePosting()
        assertThat(service.findPendingIds(10)).isEmpty()

        recheck(snapshotId, closed = true)

        assertThat(service.findPendingIds(10)).containsExactly(snapshotId)
    }

    companion object {
        private const val URL = "https://www.wanted.co.kr/wd/404345"
    }
}
