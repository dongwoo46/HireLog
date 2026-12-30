package com.hirelog.api.auth.infra.careersync

import com.hirelog.api.common.config.properties.CareerSyncProperties
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.Authentication
import org.springframework.security.core.context.SecurityContextHolder
import java.util.Base64

@DisplayName("CareerSyncKeyFilter 테스트")
class CareerSyncKeyFilterTest {
    companion object {
        private const val RIGHT_KEY = "0123456789abcdef0123456789abcdef"
    }

    private val configured =
        CareerSyncProperties(
            memberId = 7L,
            key = RIGHT_KEY,
            encryptionKey = Base64.getEncoder().encodeToString(ByteArray(32)),
        )

    @AfterEach
    fun tearDown() = SecurityContextHolder.clearContext()

    private fun authenticate(
        path: String = "/api/career-sync/manifest",
        key: String? = RIGHT_KEY,
        properties: CareerSyncProperties = configured,
    ): Authentication? {
        SecurityContextHolder.clearContext()
        val request = MockHttpServletRequest("POST", path)
        if (key != null) request.addHeader(CareerSyncKeyFilter.HEADER, key)
        CareerSyncKeyFilter(properties).doFilter(request, MockHttpServletResponse(), MockFilterChain())
        return SecurityContextHolder.getContext().authentication
    }

    @Test
    @DisplayName("맞는 키는 동기화 권한만 준다")
    fun grantsOnlySyncAuthority() {
        val authentication = authenticate()

        assertThat(authentication?.authorities?.map { it.authority }).containsExactly("ROLE_CAREER_SYNC")
    }

    @Test
    @DisplayName("키가 없거나 틀리거나 설정이 없으면 인증하지 않는다")
    fun rejectsMissingOrWrongKey() {
        assertThat(authenticate(key = null)).isNull()
        assertThat(authenticate(key = "wrong-key")).isNull()
        assertThat(authenticate(key = "", properties = CareerSyncProperties(memberId = 7L, key = ""))).isNull()
        assertThat(authenticate(properties = CareerSyncProperties())).isNull()
    }

    @Test
    @DisplayName("다른 경로에서는 키가 맞아도 인증하지 않는다")
    fun ignoresOtherPaths() {
        assertThat(authenticate(path = "/api/member-career-profile")).isNull()
    }
}
