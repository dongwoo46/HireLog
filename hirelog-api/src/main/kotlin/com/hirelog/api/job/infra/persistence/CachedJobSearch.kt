package com.hirelog.api.job.infra.persistence

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.job.domain.type.PostingStatus
import com.hirelog.api.job.infra.persistence.opensearch.JobSummaryOpenSearchQuery
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Primary
import org.springframework.dao.DataAccessException
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.time.Duration

// 색인 반영이 비동기라 쓰기 시점 무효화 불가. 새 공고와 비활성화가 늦게 보일 수 있는 상한
private const val TTL_SECONDS = 60L

// 저장 형태가 바뀌면 올림. 배포 중에는 앞 버전과 같은 Redis 를 읽음
private const val KEY_PREFIX = "job-search:v1:"

// postingStatus 는 응답용 @JsonIgnore 라 결과 JSON 에서 빠짐. 따로 담지 않으면 마감 공고가 모집 중으로 복원됨
private data class CachedResult(
    val result: JobSummarySearchResult,
    val statuses: List<PostingStatus>,
) {
    fun restore() = result.copy(items = result.items.zip(statuses) { item, status -> item.copy(postingStatus = status) })
}

/** 회원과 무관한 검색 결과만 Redis 에 잠깐 보관. 회원 값은 읽을 때마다 JobCardReader 가 붙임 */
@Primary
@Component
class CachedJobSearch(
    private val delegate: JobSearchPort,
    private val redis: StringRedisTemplate,
    private val mapper: ObjectMapper,
    private val meterRegistry: MeterRegistry,
) : JobSearchPort by delegate {
    @Autowired
    constructor(
        delegate: JobSummaryOpenSearchQuery,
        redis: StringRedisTemplate,
        objectMapper: ObjectMapper,
        meterRegistry: MeterRegistry,
    ) : this(delegate as JobSearchPort, redis, objectMapper, meterRegistry)

    override fun search(query: JobSummarySearchQuery): JobSummarySearchResult {
        // 번호 조건은 회원별이라 재사용이 거의 없음
        if (query.postingIds != PostingIdFilter()) return delegate.search(query)
        val key = keyOf(query)
        return read(key) ?: delegate.search(query).also { if (it.items.isNotEmpty()) write(key, it) }
    }

    private fun keyOf(query: JobSummarySearchQuery): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(query.toString().toByteArray())
        return KEY_PREFIX + digest.joinToString("") { "%02x".format(it) }
    }

    // 캐시 장애는 검색 실패가 아니라 색인 직접 조회
    private fun read(key: String): JobSummarySearchResult? =
        try {
            val cached = redis.opsForValue().get(key)?.let { mapper.readValue(it, CachedResult::class.java).restore() }
            count(if (cached == null) "miss" else "hit")
            cached
        } catch (e: DataAccessException) {
            fail("read", e)
        } catch (e: JsonProcessingException) {
            fail("parse", e)
        }

    private fun write(
        key: String,
        result: JobSummarySearchResult,
    ) {
        try {
            val cached = CachedResult(result, result.items.map { it.postingStatus })
            redis.opsForValue().set(key, mapper.writeValueAsString(cached), Duration.ofSeconds(TTL_SECONDS))
        } catch (e: DataAccessException) {
            fail("write", e)
        }
    }

    private fun fail(
        stage: String,
        cause: Exception,
    ): Nothing? {
        count("error")
        log.warn("[JOB_SEARCH_CACHE_FAIL] stage={}", stage, cause)
        return null
    }

    private fun count(result: String) = meterRegistry.counter("job.search.cache", "result", result).increment()
}
