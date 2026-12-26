package com.hirelog.api.auth.infra.mcp

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.data.redis.RedisConnectionFailureException
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.ValueOperations
import java.time.Duration

@DisplayName("McpRegisterLimiter 테스트")
class McpRegisterLimiterTest {

    private val redisTemplate = mockk<StringRedisTemplate>()
    private val values = mockk<ValueOperations<String, String>>()
    private val limiter = McpRegisterLimiter(redisTemplate)

    @BeforeEach
    fun setUp() {
        every { redisTemplate.opsForValue() } returns values
        every { redisTemplate.expire(any<String>(), any<Duration>()) } returns true
    }

    private fun givenCounts(minute: Long, day: Long) {
        every { values.increment(match<String> { it.startsWith("mcp:register:minute:") }) } returns minute
        every { values.increment(match<String> { it.startsWith("mcp:register:day:") }) } returns day
    }

    @Test
    @DisplayName("분당 20건, 하루 200건까지 통과한다")
    fun allowsUpToLimit() {
        givenCounts(minute = 20, day = 200)

        assertThat(limiter.tryAcquire()).isTrue()
    }

    @Test
    @DisplayName("하루 201번째는 막는다")
    fun rejectsOverDailyLimit() {
        givenCounts(minute = 1, day = 201)

        assertThat(limiter.tryAcquire()).isFalse()
    }

    @Test
    @DisplayName("분당 21번째는 막고 하루 횟수에는 세지 않는다")
    fun rejectsOverMinuteLimit() {
        givenCounts(minute = 21, day = 1)

        assertThat(limiter.tryAcquire()).isFalse()
        verify(exactly = 0) { values.increment(match<String> { it.startsWith("mcp:register:day:") }) }
    }

    @Test
    @DisplayName("첫 호출에만 만료 시간을 건다")
    fun setsExpiryOnce() {
        givenCounts(minute = 1, day = 2)

        limiter.tryAcquire()

        verify(exactly = 1) { redisTemplate.expire(any<String>(), any<Duration>()) }
        verify { redisTemplate.expire(match<String> { it.startsWith("mcp:register:minute:") }, any<Duration>()) }
    }

    @Test
    @DisplayName("Redis 가 안 되면 통과시키지 않고 실패한다")
    fun failsWhenRedisIsDown() {
        every { values.increment(any<String>()) } throws RedisConnectionFailureException("down")

        assertThatThrownBy { limiter.tryAcquire() }.isInstanceOf(RedisConnectionFailureException::class.java)
    }
}
