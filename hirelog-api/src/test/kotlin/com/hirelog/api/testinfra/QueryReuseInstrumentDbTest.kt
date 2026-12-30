package com.hirelog.api.testinfra

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import devkit.queryreuse.DevkitQueryReuse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.io.File

@Service
class QueryReuseInnerProbe(
    private val jdbc: JdbcTemplate,
) {
    fun find(id: Long) {
        jdbc.queryForList("SELECT id FROM member WHERE id = ?", id)
    }
}

@Service
class QueryReuseOuterProbe(
    private val inner: QueryReuseInnerProbe,
) {
    fun findEach(ids: List<Long>) = ids.forEach(inner::find)

    fun findThenFail(id: Long) {
        inner.find(id)
        error("조회 뒤 실패")
    }
}

/** 이미 트랜잭션 프록시인 빈. 실제 서비스 대부분이 이 모양 */
@Service
class QueryReuseTransactionalProbe(
    private val inner: QueryReuseInnerProbe,
) {
    @Transactional
    fun findEach(ids: List<Long>) = ids.forEach(inner::find)
}

/** 계측이 고장 나면 기록은 남고 반복만 0건이 되어 CI 가 계속 통과함 */
@DataJpaTest
@Import(QueryReuseInnerProbe::class, QueryReuseOuterProbe::class, QueryReuseTransactionalProbe::class)
@EnabledIfEnvironmentVariable(named = "DEVKIT_QUERY_REUSE_RUNTIME", matches = ".+")
@DisplayName("같은 조회 반복 계측 DB 테스트")
class QueryReuseInstrumentDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var outer: QueryReuseOuterProbe

    @Autowired
    private lateinit var transactional: QueryReuseTransactionalProbe

    private val mapper = jacksonObjectMapper()

    /** 일부러 만든 반복이라 판정에서 빠지는 tag 로 기록 */
    private fun recorded(call: () -> Unit): List<JsonNode> {
        val file = File(System.getenv("DEVKIT_QUERY_REUSE_RUNTIME"))
        val before = if (file.exists()) file.readLines().size else 0
        DevkitQueryReuse.tag("dev-strict").use { call() }
        return file
            .readLines()
            .drop(before)
            .map(mapper::readTree)
            .filter { "QueryReuse" in it["unit"].asText() }
    }

    @Test
    @DisplayName("안쪽 서비스가 나눠 부른 조회도 바깥 호출 하나로 묶고, 같은 값만 반복으로 센다")
    fun countsRepeatsPerOuterCall() {
        val events = recorded { outer.findEach(listOf(1, 1, 2)) }

        assertThat(events.map { it["unit"].asText() }).containsOnly("QueryReuseOuterProbe.findEach")
        assertThat(events.map { it["scope"].asText() }.distinct()).hasSize(1)
        assertThat(events.groupingBy { it["key"].asText() }.eachCount().values).containsExactlyInAnyOrder(2, 1)
    }

    @Test
    @DisplayName("트랜잭션 서비스의 호출도 하나로 묶는다")
    fun countsTransactionalService() {
        val events = recorded { transactional.findEach(listOf(1, 1)) }

        assertThat(events.map { it["unit"].asText() }).containsOnly("QueryReuseTransactionalProbe.findEach")
        assertThat(events.map { it["scope"].asText() }.distinct()).hasSize(1)
        assertThat(events).hasSize(2)
    }

    @Test
    @DisplayName("호출을 두 번 하면 서로 다른 단위라 반복으로 세지 않는다")
    fun separatesCalls() {
        val events = recorded { repeat(2) { outer.findEach(listOf(1)) } }

        assertThat(events.map { it["scope"].asText() }.distinct()).hasSize(2)
    }

    @Test
    @DisplayName("서비스가 실패해도 원래 예외가 나가고 그때까지의 조회를 남긴다")
    fun keepsRecordOnFailure() {
        val events =
            recorded {
                assertThatThrownBy { outer.findThenFail(1) }.isInstanceOf(IllegalStateException::class.java)
            }

        assertThat(events.map { it["unit"].asText() }).containsExactly("QueryReuseOuterProbe.findThenFail")
    }
}
