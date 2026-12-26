package com.hirelog.api.common.infra.redis

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory
import java.time.Duration

@DisplayName("RedisConfig 테스트")
class RedisConfigTest {

    @Test
    @DisplayName("설정한 제한 시간을 Redis 명령에 적용한다")
    fun appliesTimeout() {
        val properties = RedisProperties("localhost", 6379, "pw", Duration.ofSeconds(3))

        val factory = RedisConfig(properties).redisConnectionFactory() as LettuceConnectionFactory

        assertThat(factory.clientConfiguration.commandTimeout).isEqualTo(Duration.ofSeconds(3))
    }
}
