package com.hirelog.api.company.application

import com.hirelog.api.common.exception.BusinessException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.data.redis.core.RedisTemplate

@DisplayName("국민연금 검색 하루 횟수 테스트")
class PensionSearchQuotaTest {
    private val counts = mutableMapOf<String, Long>()
    private val redis =
        mockk<RedisTemplate<String, Any>> {
            every { opsForValue().increment(any<String>()) } answers { counts.merge(firstArg(), 1, Long::plus)!! }
            every { expire(any(), any<java.time.Duration>()) } returns true
        }
    private val quota = PensionSearchQuota(redis)

    @Test
    @DisplayName("회원마다 하루 30번, 모두 합쳐 300번까지다")
    fun limitsPerMemberAndTotal() {
        repeat(30) { quota.take(1) }
        assertThatThrownBy { quota.take(1) }.isInstanceOf(BusinessException::class.java)
        (2L..10L).forEach { member -> repeat(30) { quota.take(member) } }
        assertThatThrownBy { quota.take(11) }.isInstanceOf(BusinessException::class.java)
        assertThat(counts.keys).hasSize(12)
        verify(exactly = 12) { redis.expire(any(), any<java.time.Duration>()) }
    }
}
