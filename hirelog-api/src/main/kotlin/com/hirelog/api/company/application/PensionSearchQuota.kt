package com.hirelog.api.company.application

import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.common.logging.log
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDate

/**
 * 국민연금 검색의 하루 횟수
 *
 * 하루 10,000번 한도를 수집기(많아야 5,760번)와 함께 씀. 검색 한 번이 많아야 5번 부름
 */
@Component
class PensionSearchQuota(
    private val redisTemplate: RedisTemplate<String, Any>,
) {
    companion object {
        const val MEMBER_DAILY = 30L
        const val TOTAL_DAILY = 300L
        private const val KEY_PREFIX = "pension:search"
        private val KEY_TTL = Duration.ofDays(2)
    }

    fun take(memberId: Long) {
        val today = LocalDate.now()
        check("$KEY_PREFIX:$memberId:$today", MEMBER_DAILY)
        check("$KEY_PREFIX:all:$today", TOTAL_DAILY)
    }

    private fun check(
        key: String,
        limit: Long,
    ) {
        val count = checkNotNull(redisTemplate.opsForValue().increment(key)) { "Redis INCR returned null" }
        if (count == 1L) redisTemplate.expire(key, KEY_TTL)
        if (count > limit) {
            log.warn("[PENSION_SEARCH_LIMIT_EXCEEDED] key={}, count={}", key, count)
            throw BusinessException(BusinessErrorCode.PENSION_SEARCH_LIMIT_EXCEEDED)
        }
    }
}
