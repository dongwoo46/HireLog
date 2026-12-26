package com.hirelog.api.auth.infra.mcp

import com.hirelog.api.common.config.properties.McpProperties
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.member.domain.MemberRole
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.Authentication
import org.springframework.security.core.context.SecurityContextHolder

@DisplayName("McpServiceKeyFilter 테스트")
class McpServiceKeyFilterTest {

    private val configured = McpProperties(serviceKey = "test-key", memberId = 7L)

    @AfterEach
    fun tearDown() = SecurityContextHolder.clearContext()

    private fun authenticate(
        method: String,
        path: String,
        key: String?,
        properties: McpProperties = configured
    ): Authentication? {
        SecurityContextHolder.clearContext()
        val request = MockHttpServletRequest(method, path)
        if (key != null) request.addHeader(McpServiceKeyFilter.HEADER, key)
        McpServiceKeyFilter(properties).doFilter(request, MockHttpServletResponse(), MockFilterChain())
        return SecurityContextHolder.getContext().authentication
    }

    @Test
    @DisplayName("맞는 키면 정해 둔 계정의 일반 사용자 권한만 준다")
    fun grantsUserRole() {
        val authentication = authenticate("GET", "/api/member-job-summary", "test-key")

        assertThat(authentication?.principal).isEqualTo(AuthenticatedMember(7L, MemberRole.USER))
        assertThat(authentication?.authorities?.map { it.authority }).containsExactly("ROLE_USER")
    }

    @Test
    @DisplayName("키가 없거나 틀리면 인증하지 않는다")
    fun rejectsWrongKey() {
        assertThat(authenticate("GET", "/api/member-job-summary", null)).isNull()
        assertThat(authenticate("GET", "/api/member-job-summary", "wrong")).isNull()
    }

    @Test
    @DisplayName("MCP 도구가 부르지 않는 API 에는 키가 통하지 않는다")
    fun rejectsOtherApis() {
        assertThat(authenticate("GET", "/api/admin/incidents", "test-key")).isNull()
        assertThat(authenticate("DELETE", "/api/member-job-summary", "test-key")).isNull()
    }

    @Test
    @DisplayName("키나 계정을 설정하지 않으면 꺼져 있다")
    fun disabledWithoutConfig() {
        assertThat(authenticate("GET", "/api/member-job-summary", "", McpProperties("", 7L))).isNull()
        assertThat(authenticate("GET", "/api/member-job-summary", "test-key", McpProperties("test-key", null))).isNull()
    }
}
