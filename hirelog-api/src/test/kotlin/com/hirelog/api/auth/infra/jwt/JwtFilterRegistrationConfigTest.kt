package com.hirelog.api.auth.infra.jwt

import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("JWT 필터 등록 테스트")
class JwtFilterRegistrationConfigTest {
    @Test
    @DisplayName("서블릿 필터로는 등록하지 않는다")
    fun disablesServletRegistration() {
        val registration = JwtFilterRegistrationConfig().jwtServletRegistration(mockk(relaxed = true))

        assertThat(registration.isEnabled).isFalse()
    }
}
