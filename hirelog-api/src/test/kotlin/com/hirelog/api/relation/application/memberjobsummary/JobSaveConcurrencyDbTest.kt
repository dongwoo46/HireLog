package com.hirelog.api.relation.application.memberjobsummary

import com.hirelog.api.company.infra.persistence.jdbc.CompanyInfoJdbcQuery
import com.hirelog.api.job.application.crawl.CrawlCandidateStoreDbTest
import com.hirelog.api.job.application.crawl.CrawlCandidateSubmitService
import com.hirelog.api.relation.domain.model.JobRating
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import com.hirelog.api.testinfra.PostgresJpaTestBase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.TestPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 요청마다 실제로 커밋해야 겹침이 드러나 시험 전체를 감싸는 트랜잭션을 끔 */
@DataJpaTest
@TestPropertySource(
    properties = [
        "spring.datasource.hikari.auto-commit=true",
        "spring.jpa.properties.hibernate.connection.provider_disables_autocommit=false",
    ],
)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(
    CrawlCandidateStoreDbTest.StoreConfig::class,
    JobRatingWriteService::class,
    JobSaveWriteService::class,
    CompanyInfoJdbcQuery::class,
)
@DisplayName("겹친 저장 요청 DB 테스트")
class JobSaveConcurrencyDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var saves: JobSaveWriteService

    @Autowired
    private lateinit var ratings: JobRatingWriteService

    @Autowired
    private lateinit var submitService: CrawlCandidateSubmitService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var transactions: PlatformTransactionManager

    private var memberId = 0L

    /** 같은 회사의 두 공고 */
    private var first = 0L
    private var second = 0L

    @BeforeEach
    fun storePostings() {
        jdbc.execute("TRUNCATE member, company_profile, crawl_candidate, job_summary, job_snapshot RESTART IDENTITY CASCADE")
        val candidateId =
            idOf(
                "INSERT INTO crawl_candidate (url, platform, brand_name, position_name, status, detail)" +
                    " VALUES ('https://www.wanted.co.kr/wd/1', 'WANTED', '예시회사', '백엔드 개발자', 'PENDING', ?::jsonb) RETURNING id",
                javaClass.getResource("/crawl/wanted_detail.json")!!.readText(),
            )
        submitService.submit(candidateId)
        first = idOf("SELECT id FROM job_summary")
        second = copyFirst()
        collectCompany()
        memberId =
            idOf(
                "INSERT INTO member (email, username, role, status, created_at, updated_at, version)" +
                    " VALUES ('a@example.com', 'a', 'USER', 'ACTIVE', now(), now(), 0) RETURNING id",
            )
    }

    private fun copyFirst(): Long {
        val columns =
            jdbc
                .queryForList(
                    "SELECT column_name FROM information_schema.columns WHERE table_name = 'job_summary'" +
                        " AND column_name NOT IN ('id', 'job_snapshot_id')",
                    String::class.java,
                ).joinToString()
        return idOf(
            "INSERT INTO job_summary (job_snapshot_id, $columns) SELECT job_snapshot_id + 1, $columns FROM job_summary RETURNING id",
        )
    }

    private fun collectCompany() {
        val companyId =
            idOf("INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', '1', '예시회사') RETURNING id")
        jdbc.update(
            "INSERT INTO company_source_data (company_profile_id, source, status, payload, fetched_at)" +
                " VALUES (?, 'WANTED', 'FETCHED', '{}'::jsonb, now())",
            companyId,
        )
    }

    private fun idOf(
        sql: String,
        vararg args: Any,
    ): Long = jdbc.queryForObject(sql, Long::class.java, *args)!!

    private fun save(
        posting: Long,
        level: CompanyInterestLevel,
    ) = saves.save(memberId, posting, level)

    private fun levels(): List<String> = jdbc.queryForList("SELECT level FROM member_company_interest", String::class.java)

    private fun savedCount(): Long = idOf("SELECT count(*) FROM member_job_summary WHERE save_type <> 'UNSAVED'")

    /** early 가 커밋하기 전에 late 를 시작 */
    private fun overlap(
        early: () -> Unit,
        late: () -> Unit,
    ) {
        val pool = Executors.newFixedThreadPool(2)
        val changed = CountDownLatch(1)
        val held =
            pool.submit {
                TransactionTemplate(transactions).executeWithoutResult {
                    early()
                    changed.countDown()
                    Thread.sleep(HOLD_MS)
                }
            }
        val waiting =
            pool.submit {
                changed.await()
                late()
            }
        held.get(WAIT_SECONDS, TimeUnit.SECONDS)
        waiting.get(WAIT_SECONDS, TimeUnit.SECONDS)
        pool.shutdown()
    }

    @Test
    @DisplayName("한 공고에서 제외하는 동안 같은 회사의 다른 공고를 저장 해제해도 제외가 남는다")
    fun keepsExclusion() {
        save(second, CompanyInterestLevel.INTERESTED)

        overlap({ save(first, CompanyInterestLevel.EXCLUDED) }, { saves.unsave(memberId, second) })

        assertThat(levels()).containsExactly("EXCLUDED")
    }

    @Test
    @DisplayName("같은 회사의 두 공고를 함께 저장 해제하면 단계도 지워진다")
    fun clearsLevelWhenBothUnsaved() {
        save(first, CompanyInterestLevel.TOP)
        save(second, CompanyInterestLevel.TOP)

        overlap({ saves.unsave(memberId, first) }, { saves.unsave(memberId, second) })

        assertThat(savedCount()).isZero()
        assertThat(levels()).isEmpty()
    }

    @Test
    @DisplayName("한 공고를 저장하는 동안 같은 회사의 다른 공고를 저장 해제해도 고른 단계가 남는다")
    fun keepsChosenLevel() {
        save(second, CompanyInterestLevel.INTERESTED)

        overlap({ save(first, CompanyInterestLevel.TOP) }, { saves.unsave(memberId, second) })

        assertThat(savedCount()).isEqualTo(1)
        assertThat(levels()).containsExactly("TOP")
    }

    @Test
    @DisplayName("같은 회사의 저장, 해제, 평점이 한꺼번에 와도 모두 성공하고 저장과 단계가 맞는다")
    fun keepsStateConsistent() {
        val requests: List<() -> Any?> =
            listOf(
                { save(first, CompanyInterestLevel.TOP) },
                { save(second, CompanyInterestLevel.WATCHING) },
                { saves.unsave(memberId, first) },
                { saves.unsave(memberId, second) },
                { ratings.rate(memberId, first, JobRating(total = 3)) },
                { ratings.rate(memberId, first, JobRating(total = 5)) },
            )
        repeat(ROUNDS) {
            val barrier = CyclicBarrier(requests.size)
            val pool = Executors.newFixedThreadPool(requests.size)
            requests
                .map { request ->
                    pool.submit {
                        barrier.await()
                        request()
                    }
                }.forEach { it.get(WAIT_SECONDS, TimeUnit.SECONDS) }
            pool.shutdown()

            assertThat(levels().isEmpty()).isEqualTo(savedCount() == 0L)
            assertThat(idOf("SELECT count(*) FROM member_job_summary")).isEqualTo(2)
        }
    }

    private companion object {
        const val HOLD_MS = 500L
        const val WAIT_SECONDS = 20L
        const val ROUNDS = 10
    }
}
