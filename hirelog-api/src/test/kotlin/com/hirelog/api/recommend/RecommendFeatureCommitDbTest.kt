package com.hirelog.api.recommend

import com.hirelog.api.job.application.crawl.CrawlCandidateStoreDbTest
import com.hirelog.api.job.application.crawl.CrawlCandidateSubmitService
import com.hirelog.api.job.application.summary.query.JobJudgement
import com.hirelog.api.recommend.application.feature.RecommendFeature
import com.hirelog.api.recommend.application.feature.RecommendFeatureWriteService
import com.hirelog.api.recommend.infra.persistence.jdbc.RecommendFeatureJdbcStore
import com.hirelog.api.testinfra.PostgresJpaTestBase
import com.zaxxer.hikari.HikariDataSource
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

/** 시험을 감싸는 트랜잭션이 있으면 커밋 누락이 안 보여 끔 */
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(
    CrawlCandidateStoreDbTest.StoreConfig::class,
    RecommendFeatureJdbcStore::class,
    RecommendFeatureWriteService::class,
)
@DisplayName("추천 재료 커밋 DB 테스트")
class RecommendFeatureCommitDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var writeService: RecommendFeatureWriteService

    @Autowired
    private lateinit var submitService: CrawlCandidateSubmitService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var transactions: PlatformTransactionManager

    @Autowired
    private lateinit var dataSource: HikariDataSource

    private fun <T : Any> committed(block: () -> T): T = TransactionTemplate(transactions).execute { block() }!!

    private fun idOf(
        sql: String,
        vararg args: Any,
    ): Long = jdbc.queryForObject(sql, Long::class.java, *args)!!

    @BeforeEach
    @AfterEach
    fun clear() {
        committed { jdbc.update("TRUNCATE member, crawl_candidate, job_summary, job_snapshot, outbox_event RESTART IDENTITY CASCADE") }
    }

    @Test
    @DisplayName("저장한 값은 다른 연결에서도 보인다")
    fun commits() {
        assertThat(dataSource.isAutoCommit).describedAs("운영과 같은 연결 설정").isFalse()
        committed {
            submitService.submit(
                idOf(
                    "INSERT INTO crawl_candidate (url, platform, brand_name, position_name, status, detail)" +
                        " VALUES ('https://www.wanted.co.kr/wd/1', 'WANTED', '예시회사', '백엔드 개발자', 'PENDING', ?::jsonb) RETURNING id",
                    javaClass.getResource("/crawl/wanted_detail.json")!!.readText(),
                ),
            )
        }
        val jobId = committed { idOf("SELECT id FROM job_summary") }
        val memberId =
            committed {
                idOf(
                    "INSERT INTO member (email, username, role, status, created_at, updated_at, version)" +
                        " VALUES ('a@example.com', 'a', 'USER', 'ACTIVE', now(), now(), 0) RETURNING id",
                )
            }

        writeService.save(memberId, mapOf(jobId to RecommendFeature(null, JobJudgement(emptyList(), 0, null, null, null, null))))

        assertThat(committed { idOf("SELECT count(*) FROM recommend_feature") }).isEqualTo(1)
    }
}
