package com.hirelog.api.career

import com.hirelog.api.career.application.CareerFile
import com.hirelog.api.career.application.CareerFileHash
import com.hirelog.api.career.application.CareerKind
import com.hirelog.api.career.application.CareerSyncService
import com.hirelog.api.career.infra.crypto.AesCareerCipher
import com.hirelog.api.career.infra.persistence.jdbc.CareerDocumentJdbcStore
import com.hirelog.api.common.config.properties.CareerSyncProperties
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.job.application.crawl.CrawlCandidateStoreDbTest
import com.hirelog.api.testinfra.PostgresJpaTestBase
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.security.MessageDigest
import java.util.Base64
import java.util.TimeZone
import java.util.UUID

@DataJpaTest
@Import(CrawlCandidateStoreDbTest.StoreConfig::class, CareerDocumentJdbcStore::class, CareerSyncService::class)
@DisplayName("커리어 기록 저장 DB 테스트")
class CareerSyncDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var store: CareerDocumentJdbcStore

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    // 직접 만들면 조회 반복 계측(QueryReuseInstrument)에서 빠짐
    @Autowired
    private lateinit var service: CareerSyncService

    @TestConfiguration
    class CipherConfig {
        @Bean
        fun careerCipher() = cipherOf(7)
    }

    private companion object {
        fun cipherOf(seed: Byte) =
            AesCareerCipher(CareerSyncProperties(encryptionKey = Base64.getEncoder().encodeToString(ByteArray(32) { seed })))
    }

    private fun member(): Long {
        val name = "career-${UUID.randomUUID()}"
        return jdbc.queryForObject(
            """
            INSERT INTO member (email, username, role, status, created_at, updated_at)
            VALUES (?, ?, 'USER', 'ACTIVE', now(), now()) RETURNING id
            """,
            Long::class.java,
            "$name@example.com",
            name,
        )!!
    }

    private fun file(
        path: String,
        content: String = "본문 $path",
    ) = CareerFile(CareerKind.CAREER_LOG, path, content)

    private fun hashOf(file: CareerFile) =
        CareerFileHash(
            file.kind,
            file.path,
            MessageDigest.getInstance("SHA-256").digest(file.content.toByteArray()).joinToString("") { "%02x".format(it) },
        )

    private fun count(memberId: Long) =
        jdbc.queryForObject("SELECT count(*) FROM career_document WHERE member_id = ?", Int::class.java, memberId)

    @Test
    @DisplayName("저장한 행에 본문과 파일 이름이 평문으로 없다")
    fun storesNoPlaintext() {
        val memberId = member()
        service.save(memberId, listOf(file("entries/secret-project.md", "비밀 업무 내용")))

        val row =
            jdbc.queryForMap("SELECT name_cipher, content_cipher FROM career_document WHERE member_id = ?", memberId)
        val stored = row.values.joinToString { String(it as ByteArray) }

        assertThat(stored).doesNotContain("secret-project").doesNotContain("비밀 업무 내용")
    }

    @Test
    @DisplayName("같은 묶음을 두 번 보내도 행이 늘지 않는다")
    fun savingTwiceKeepsRowCount() {
        val memberId = member()
        val files = listOf(file("a.md"), file("b.md"))

        service.save(memberId, files)
        service.save(memberId, files)

        assertThat(count(memberId)).isEqualTo(2)
    }

    @Test
    @DisplayName("새 파일과 바뀐 파일만 달라고 답한다")
    fun asksOnlyForChangedFiles() {
        val memberId = member()
        service.save(memberId, listOf(file("a.md"), file("b.md")))

        val plan = service.plan(memberId, listOf(hashOf(file("a.md")), hashOf(file("b.md", "고침")), hashOf(file("c.md"))))

        assertThat(plan.upload.map { it.path }).containsExactly("b.md", "c.md")
        assertThat(plan.deleted).isZero()
    }

    @Test
    @DisplayName("목록에 없는 파일은 지운다")
    fun deletesMissingFiles() {
        val memberId = member()
        val files = (1..5).map { file("$it.md") }
        service.save(memberId, files)

        val plan = service.plan(memberId, files.drop(1).map(::hashOf))

        assertThat(plan.deleted).isEqualTo(1)
        assertThat(count(memberId)).isEqualTo(4)
    }

    @Test
    @DisplayName("20%를 넘게 지우는 목록은 거절하고 아무것도 지우지 않는다")
    fun rejectsMassDelete() {
        val memberId = member()
        val files = (1..5).map { file("$it.md") }
        service.save(memberId, files)

        assertThatThrownBy { service.plan(memberId, files.drop(2).map(::hashOf)) }
            .isInstanceOf(BusinessException::class.java)
        assertThat(count(memberId)).isEqualTo(5)
    }

    @Test
    @DisplayName("암호화 키를 바꾸면 옛 행을 지우고 전부 다시 올리게 한다")
    fun replacesRowsAfterKeyChange() {
        val memberId = member()
        val files = (1..5).map { file("$it.md") }
        service.save(memberId, files)

        val plan = CareerSyncService(store, cipherOf(9)).plan(memberId, files.map(::hashOf))

        assertThat(plan.upload).hasSize(5)
        assertThat(plan.deleted).isEqualTo(5)
        assertThat(count(memberId)).isZero()
    }

    @Test
    @DisplayName("올릴 것이 없다고 답한 때만 동기화 시각을 남긴다")
    fun recordsSyncOnlyWhenNothingToUpload() {
        val memberId = member()
        val files = listOf(file("a.md"))

        service.plan(memberId, files.map(::hashOf))
        assertThat(service.findSyncedAt(memberId)).isNull()

        service.save(memberId, files)
        service.plan(memberId, files.map(::hashOf))

        assertThat(service.findSyncedAt(memberId)).isNotNull()
    }

    @Test
    @DisplayName("마지막 동기화가 7일 넘게 지나면 멈춘 것으로 본다")
    fun detectsStalledSync() {
        val memberId = member()
        service.plan(memberId, emptyList())
        assertThat(service.isStalled()).isFalse()

        jdbc.update("UPDATE career_sync_state SET synced_at = synced_at - interval '8 days' WHERE member_id = ?", memberId)

        assertThat(service.isStalled()).isTrue()
    }

    @Test
    @DisplayName("JVM 시간대가 UTC 여도 저장하는 시각은 한국 시각이다")
    fun recordsTimesInKst() {
        val memberId = member()
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            service.plan(memberId, emptyList())
            service.save(memberId, listOf(file("entries/a.md")))
        } finally {
            TimeZone.setDefault(zone)
        }

        assertThat(secondsFromKstNow("career_sync_state", "synced_at", memberId)).isLessThan(60.0)
        assertThat(secondsFromKstNow("career_document", "updated_at", memberId)).isLessThan(60.0)
    }

    private fun secondsFromKstNow(
        table: String,
        column: String,
        memberId: Long,
    ) = jdbc.queryForObject(
        "SELECT abs(extract(epoch FROM $column - timezone('Asia/Seoul', now()))) FROM $table WHERE member_id = ?",
        Double::class.java,
        memberId,
    )!!

    @Test
    @DisplayName("키만 있고 계정이나 암호화 키가 없거나 키가 짧으면 거절한다")
    fun rejectsPartialConfiguration() {
        val encryption = Base64.getEncoder().encodeToString(ByteArray(32))
        listOf(
            CareerSyncProperties(key = "k".repeat(32)),
            CareerSyncProperties(memberId = 1, key = "k".repeat(32)),
            CareerSyncProperties(memberId = 1, key = "short", encryptionKey = encryption),
            CareerSyncProperties(encryptionKey = "c2hvcnQ="),
        ).forEach { assertThatThrownBy { AesCareerCipher(it) }.isInstanceOf(IllegalStateException::class.java) }
    }
}
