package com.hirelog.api.incident.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.common.config.QuerydslConfig
import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.incident.application.port.PipelineRunQuery
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.incident.domain.IncidentStatus
import com.hirelog.api.testinfra.PostgresJpaTestBase
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.AutoConfigurationPackage
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.ComponentScan
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate

@DataJpaTest
@Import(IncidentDbTest.IncidentConfig::class)
@DisplayName("장애 기록 DB 테스트")
class IncidentDbTest : PostgresJpaTestBase() {

    @Configuration
    @AutoConfigurationPackage(basePackages = ["com.hirelog.api"])
    @ComponentScan(
        "com.hirelog.api.incident.infra.persistence.jpa",
        "com.hirelog.api.member.infra.persistence",
        "com.hirelog.api.notification.infra.persistence"
    )
    @Import(
        QuerydslConfig::class, IncidentWriteService::class,
        IncidentReadService::class, IncidentNotifyService::class
    )
    class IncidentConfig {
        @Bean
        fun objectMapper(): ObjectMapper = jacksonObjectMapper()
    }

    @Autowired
    private lateinit var writeService: IncidentWriteService

    @Autowired
    private lateinit var readService: IncidentReadService

    @Autowired
    private lateinit var notifyService: IncidentNotifyService

    @Autowired
    private lateinit var runQuery: PipelineRunQuery

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    private val kind = IncidentKind.POSTING_STORE_FAILED

    private fun insertMember(name: String, role: String, status: String = "ACTIVE") {
        jdbc.update(
            """
            INSERT INTO member (email, username, role, status, created_at, updated_at, version)
            VALUES (?, ?, ?, ?, now(), now(), 0)
            """,
            "$name@example.com", name, role, status
        )
    }

    private fun insertRun(status: String, hoursAgo: Int) {
        jdbc.update(
            """
            INSERT INTO pipeline_run (job_name, status, started_at, finished_at)
            VALUES ('wanted-crawl', ?, timezone('Asia/Seoul', now()) - make_interval(hours => ?),
                    timezone('Asia/Seoul', now()))
            """,
            status, hoursAgo
        )
    }

    @Test
    @DisplayName("같은 장애는 한 건에 횟수만 올리고, 해결된 뒤 다시 나면 새로 남긴다")
    fun countsRepeats() {
        writeService.raise(kind, "첫 번째")
        writeService.raise(kind, "두 번째", mapOf("id" to 7))
        val open = readService.findPage(IncidentStatus.OPEN, 0, 20).items.single()
        writeService.resolveByAdmin(open.id)
        writeService.raise(kind, "세 번째")

        assertThat(open.occurrenceCount).isEqualTo(2)
        assertThat(open.message).isEqualTo("두 번째")
        assertThat(open.detail).containsEntry("id", 7)
        assertThat(readService.findPage(null, 0, 20).totalElements).isEqualTo(2)
        assertThat(readService.overview().openCount).isEqualTo(1)
    }

    @Test
    @DisplayName("해결 처리는 두 번 눌러도 되고, 없는 장애면 오류다")
    fun resolvesByAdmin() {
        writeService.raise(kind, "장애")
        val id = readService.findPage(null, 0, 20).items.single().id

        repeat(2) { writeService.resolveByAdmin(id) }

        assertThat(readService.findPage(IncidentStatus.RESOLVED, 0, 20).items.single().resolution?.name)
            .isEqualTo("MANUAL")
        assertThatThrownBy { writeService.resolveByAdmin(id + 1) }.isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    @DisplayName("활성 관리자에게만 장애당 한 번 알린다")
    fun notifiesActiveAdminsOnce() {
        insertMember("admin", "ADMIN")
        insertMember("stopped", "ADMIN", "SUSPENDED")
        insertMember("user", "USER")
        writeService.raise(kind, "장애")

        assertThat(notifyService.notifyNext()?.emails).containsExactly("admin@example.com")
        writeService.raise(kind, "같은 장애")

        assertThat(notifyService.notifyNext()).isNull()
        val types: List<String> = jdbc.queryForList("SELECT type FROM notification", String::class.java)
        assertThat(types).containsExactly("SYSTEM_INCIDENT")
    }

    @Test
    @DisplayName("관리자가 없으면 알린 것으로 표시하지 않는다")
    fun keepsUnnotifiedWithoutAdmin() {
        writeService.raise(kind, "장애")

        assertThat(notifyService.notifyNext()).isNull()
        assertThat(readService.findPage(null, 0, 20).items.single().notifiedAt).isNull()
    }

    @Test
    @DisplayName("마지막 수집과 마지막 정상 수집을 따로 보여준다")
    fun showsLastRuns() {
        assertThat(readService.overview().lastRun).isNull()
        insertRun("SUCCEEDED", 12)
        insertRun("BLOCKED", 1)

        val overview = readService.overview()

        assertThat(overview.lastRun?.status?.name).isEqualTo("BLOCKED")
        assertThat(overview.lastSucceededRun?.finishedAt).isNotNull()
    }

    @Test
    @DisplayName("마지막 시작이 기준 시간을 넘겼는지 DB 시각으로 판단한다")
    fun judgesSilence() {
        assertThat(runQuery.isLastStartOlderThan("wanted-crawl", 14)).isNull()
        insertRun("SUCCEEDED", 15)
        assertThat(runQuery.isLastStartOlderThan("wanted-crawl", 14)).isTrue()
        insertRun("FAILED", 13)
        assertThat(runQuery.isLastStartOlderThan("wanted-crawl", 14)).isFalse()
    }

    @Test
    @DisplayName("성공한 수집은 활성 관리자에게 회차당 한 번, 저장 건수와 함께 알린다")
    fun notifiesSucceededRunOnce() {
        insertMember("admin", "ADMIN")
        insertRun("SUCCEEDED", 2)
        insertRun("BLOCKED", 1)
        jdbc.update(
            """UPDATE pipeline_run SET metrics = '{"details":{"saved":20,"failed":1}}' WHERE status = 'SUCCEEDED'"""
        )

        assertThat(notifyService.notifyNextSucceededRun()).isTrue()
        assertThat(notifyService.notifyNextSucceededRun()).isFalse()

        val row = jdbc.queryForMap("SELECT type, reference_type, message FROM notification")
        assertThat(row["type"]).isEqualTo("CRAWL_SUCCEEDED")
        assertThat(row["reference_type"]).isEqualTo("PIPELINE_RUN")
        assertThat(row["message"]).isEqualTo("새 공고 20건 저장 (읽기 실패 1건)")
    }

    @Test
    @DisplayName("회사만 모은 회차는 회사 수를 함께 알린다")
    fun notifiesCollectedCompanies() {
        insertMember("admin", "ADMIN")
        insertRun("SUCCEEDED", 1)
        jdbc.update("""UPDATE pipeline_run SET metrics = '{"details":{"saved":0},"companies":{"saved":7}}'""")

        assertThat(notifyService.notifyNextSucceededRun()).isTrue()

        assertThat(jdbc.queryForObject("SELECT message FROM notification", String::class.java))
            .isEqualTo("새 공고 0건, 회사 7곳 저장")
    }

    @Test
    @DisplayName("수집 실행 기록을 성공과 실패 모두 최신순으로 보여준다")
    fun listsRunsNewestFirst() {
        insertRun("SUCCEEDED", 3)
        insertRun("FAILED", 2)
        insertRun("BLOCKED", 1)

        val page = readService.findRuns(0, 2)

        assertThat(page.items.map { it.status.name }).containsExactly("BLOCKED", "FAILED")
        assertThat(page.totalElements).isEqualTo(3)
    }
}
