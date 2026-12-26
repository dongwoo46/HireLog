package com.hirelog.api.auth.infra.mcp

import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 로그인 없는 공고 등록의 전체 합계 제한
 *
 * - MCP 서버의 한도는 API 주소를 직접 부르면 피할 수 있음
 * - 호출자별이 아닌 합계: 모두 한 계정으로 들어감
 */
@Component
class McpRegisterLimiter(
    private val redisTemplate: StringRedisTemplate
) {

    companion object {
        // MCP 서버의 MCP_WRITE_RATE_LIMIT_PER_MIN, MCP_WRITE_LIMIT_PER_DAY 기본값과 같은 수
        private const val LIMIT_PER_MINUTE = 20L
        private const val LIMIT_PER_DAY = 200L
        private const val KEY_PREFIX = "mcp:register"
    }

    fun tryAcquire(): Boolean {
        val minute = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)
        return count("$KEY_PREFIX:minute:$minute", Duration.ofMinutes(2)) <= LIMIT_PER_MINUTE &&
            count("$KEY_PREFIX:day:${LocalDate.now()}", Duration.ofDays(2)) <= LIMIT_PER_DAY
    }

    private fun count(key: String, ttl: Duration): Long {
        val count = checkNotNull(redisTemplate.opsForValue().increment(key)) { "Redis INCR returned null: $key" }
        if (count == 1L) redisTemplate.expire(key, ttl)
        return count
    }
}
