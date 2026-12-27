package com.hirelog.api.recommend

import com.hirelog.api.job.application.crawl.CrawlCandidateStoreDbTest
import com.hirelog.api.job.application.crawl.CrawlCandidateSubmitService
import com.hirelog.api.notification.infra.persistence.jpa.adapter.NotificationJpaCommandAdapter
import com.hirelog.api.recommend.application.compute.ComputeProgress
import com.hirelog.api.recommend.application.compute.RecommendRequestStatus
import com.hirelog.api.recommend.application.compute.RecommendRequestWriteService
import com.hirelog.api.recommend.infra.persistence.jdbc.RecommendRequestJdbcStore
import com.hirelog.api.recommend.infra.persistence.jdbc.RecommendationJdbcStore
import com.hirelog.api.testinfra.PostgresJpaTestBase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 시험을 감싸는 트랜잭션이 있으면 커밋 누락과 동시 요청이 안 보여 끔 */
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(
    CrawlCandidateStoreDbTest.StoreConfig::class,
    NotificationJpaCommandAdapter::class,
    RecommendRequestJdbcStore::class,
    RecommendationJdbcStore::class,
    RecommendRequestWriteService::class,
)
@DisplayName("지금 계산 요청 DB 테스트")
class RecommendRequestDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var store: RecommendRequestJdbcStore

    @Autowired
    private lateinit var writeService: RecommendRequestWriteService

    @Autowired
    private lateinit var submitService: CrawlCandidateSubmitService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var transactions: PlatformTransactionManager

    private var memberId = 0L

    private fun <T : Any> committed(block: () -> T): T = TransactionTemplate(transactions).execute { block() }!!

    private fun change(
        sql: String,
        vararg args: Any,
    ) = committed { jdbc.update(sql, *args) }

    private fun idOf(
        sql: String,
        vararg args: Any,
    ): Long = committed { jdbc.queryForObject(sql, Long::class.java, *args)!! }

    private fun finish(status: RecommendRequestStatus) =
        change("UPDATE recommend_request SET status = ?, finished_at = timezone('Asia/Seoul', now())", status.name)

    @BeforeEach
    fun addMember() {
        memberId =
            idOf(
                "INSERT INTO member (email, username, role, status, created_at, updated_at, version)" +
                    " VALUES ('a@example.com', 'a', 'USER', 'ACTIVE', now(), now(), 0) RETURNING id",
            )
    }

    @AfterEach
    fun clear() {
        change("TRUNCATE member, crawl_candidate, job_summary, job_snapshot, outbox_event, notification RESTART IDENTITY CASCADE")
        change("TRUNCATE pipeline_run")
    }

    @Test
    @DisplayName("동시에 여러 번 눌러도 요청은 하나이고 다른 연결에서도 보인다")
    fun keepsOneRequest() {
        val clicks = 4
        val barrier = CyclicBarrier(clicks)
        val pool = Executors.newFixedThreadPool(clicks)
        val results =
            List(clicks) {
                pool.submit {
                    barrier.await(10, TimeUnit.SECONDS)
                    writeService.add(memberId)
                }
            }
        results.forEach { it.get(20, TimeUnit.SECONDS) }
        pool.shutdown()

        assertThat(jdbc.queryForObject("SELECT count(*) FROM recommend_request", Int::class.java)).isEqualTo(1)
        assertThat(store.find(memberId)!!.status).isEqualTo(RecommendRequestStatus.WAITING)
    }

    @Test
    @DisplayName("기다리거나 계산 중이면 그대로 두고, 끝난 뒤에 누르면 새 요청으로 바꾼다")
    fun replacesFinishedOnly() {
        writeService.add(memberId)
        val first = store.find(memberId)!!
        change("UPDATE recommend_request SET status = 'RUNNING', started_at = requested_at")
        writeService.add(memberId)
        assertThat(store.find(memberId)!!.status).isEqualTo(RecommendRequestStatus.RUNNING)
        assertThat(store.find(memberId)!!.requestedAt).isEqualTo(first.requestedAt)

        finish(RecommendRequestStatus.FAILED)
        writeService.notifyNext()
        writeService.add(memberId)

        val again = store.find(memberId)!!
        assertThat(again.status).isEqualTo(RecommendRequestStatus.WAITING)
        assertThat(again.requestedAt).isAfter(first.requestedAt)
        assertThat(again.finishedAt).isNull()
        // 새 요청의 끝남도 다시 알림
        finish(RecommendRequestStatus.SUCCEEDED)
        assertThat(writeService.notifyNext()).isEqualTo(memberId)
    }

    @Test
    @DisplayName("끝남은 요청마다 한 번만 알리고, 성공과 바뀐 점수 없음과 실패를 다르게 적는다")
    fun notifiesOnce() {
        writeService.add(memberId)
        assertThat(writeService.notifyNext()).isNull()

        finish(RecommendRequestStatus.SUCCEEDED)
        assertThat(writeService.notifyNext()).isEqualTo(memberId)
        assertThat(writeService.notifyNext()).isNull()

        writeService.add(memberId)
        change(
            "INSERT INTO recommend_model (kind, member_id, status, parameters, validation, sample_count, created_at)" +
                " VALUES ('TASTE', ?, 'ACTIVE', '{}', '{}', 3, now())",
            memberId,
        )
        finish(RecommendRequestStatus.SUCCEEDED)
        writeService.notifyNext()
        writeService.add(memberId)
        finish(RecommendRequestStatus.FAILED)
        writeService.notifyNext()
        // 새 공고는 읽지 못했지만 점수는 새로 남은 실패
        writeService.add(memberId)
        change("UPDATE recommend_model SET created_at = created_at + interval '1 minute'")
        finish(RecommendRequestStatus.FAILED)
        writeService.notifyNext()

        assertThat(jdbc.queryForList("SELECT title FROM notification ORDER BY id", String::class.java))
            .containsExactly("추천 계산이 끝났어요", "추천 순위를 새로 계산했어요", "추천을 계산하지 못했어요", "추천을 끝까지 계산하지 못했어요")
    }

    @Test
    @DisplayName("10분 넘게 기다리거나 누른 지 3시간이 넘도록 계산 중인 요청만 밀린 것으로 본다")
    fun findsDelayed() {
        writeService.add(memberId)
        assertThat(store.hasDelayed()).isFalse()

        change("UPDATE recommend_request SET requested_at = requested_at - interval '11 minutes'")
        assertThat(store.hasDelayed()).isTrue()
        assertThat(store.find(memberId)!!.isDelayed).isTrue()

        change("UPDATE recommend_request SET status = 'RUNNING', started_at = timezone('Asia/Seoul', now())")
        assertThat(store.hasDelayed()).isFalse()
        // 되풀이해 꺼지면 시작 시각은 새로 찍힘
        change("UPDATE recommend_request SET requested_at = requested_at - interval '3 hours'")
        assertThat(store.hasDelayed()).isTrue()

        finish(RecommendRequestStatus.SUCCEEDED)
        assertThat(store.hasDelayed()).isFalse()
    }

    @Test
    @DisplayName("수집기가 다른 추천 계산을 하는 동안 기다리는 것은 밀린 것이 아니다")
    fun waitsForRunningCompute() {
        writeService.add(memberId)
        change("UPDATE recommend_request SET requested_at = requested_at - interval '11 minutes'")
        change(
            "INSERT INTO pipeline_run (job_name, status, started_at)" +
                " VALUES ('recommend-vector', 'RUNNING', timezone('Asia/Seoul', now()) - interval '15 minutes')",
        )
        assertThat(store.hasDelayed()).isFalse()
        // 오래 꺼졌던 수집기가 다시 켜져 이 요청을 계산하는 중
        change("UPDATE recommend_request SET status = 'RUNNING', requested_at = requested_at - interval '4 hours'")
        assertThat(store.hasDelayed()).isFalse()

        // 꺼진 수집기가 남긴 기록
        change("UPDATE pipeline_run SET started_at = started_at - interval '1 hour'")
        assertThat(store.hasDelayed()).isTrue()
    }

    @Test
    @DisplayName("진행은 커리어 파일과 같은 모델로 읽은 활성 공고만 센다")
    fun countsProgress() {
        val candidateId =
            idOf(
                "INSERT INTO crawl_candidate (url, platform, brand_name, position_name, status, detail)" +
                    " VALUES ('https://www.wanted.co.kr/wd/1', 'WANTED', '예시회사', '백엔드 개발자', 'PENDING', ?::jsonb) RETURNING id",
                javaClass.getResource("/crawl/wanted_detail.json")!!.readText(),
            )
        submitService.submit(candidateId)
        change(
            "INSERT INTO member_career_profile (member_id, model, created_on, interest_work_vectors, interest_requirement_vectors," +
                " topics, topic_classifier, uploaded_at) VALUES (?, 'model-a', now(), 'a', 'a', '{}', '{}', now())",
            memberId,
        )
        assertThat(store.findProgress(memberId)).isEqualTo(ComputeProgress(0, 1))

        fun read(model: String) =
            change(
                "INSERT INTO job_text_vector SELECT id, ?, 'REQUIREMENT', 0, '{1}', repeat('h', 32), now() FROM job_summary",
                model,
            )
        read("model-b")
        assertThat(store.findProgress(memberId).done).isZero()
        read("model-a")
        assertThat(store.findProgress(memberId)).isEqualTo(ComputeProgress(1, 1))
    }
}
