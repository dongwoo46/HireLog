package com.hirelog.api.auth.infra.mcp

import com.hirelog.api.common.config.properties.McpProperties
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.member.domain.MemberRole
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.core.context.SecurityContextHolder

@DisplayName("McpClientFilter 테스트")
class McpClientFilterTest {
    private val registerLimiter = mockk<McpRegisterLimiter>()
    private lateinit var response: MockHttpServletResponse
    private lateinit var chain: MockFilterChain

    @BeforeEach
    fun setUp() {
        every { registerLimiter.tryAcquire() } returns true
    }

    @AfterEach
    fun tearDown() = SecurityContextHolder.clearContext()

    private fun authenticate(
        method: String,
        path: String,
        client: String? = McpClientFilter.MCP_CLIENT,
        properties: McpProperties = McpProperties(memberId = 7L),
    ): Authentication? {
        val request = MockHttpServletRequest(method, path)
        if (client != null) request.addHeader(McpClientFilter.HEADER, client)
        response = MockHttpServletResponse()
        chain = MockFilterChain()
        McpClientFilter(properties, registerLimiter).doFilter(request, response, chain)
        return SecurityContextHolder.getContext().authentication
    }

    @Test
    @DisplayName("로그인 없는 공고 검색과 상세는 MCP 요청 표시가 있을 때만 연다")
    fun opensPostingReadOnlyForMcp() {
        fun matches(
            method: String,
            path: String,
            client: String? = McpClientFilter.MCP_CLIENT,
        ): Boolean {
            val request = MockHttpServletRequest(method, path)
            if (client != null) request.addHeader(McpClientFilter.HEADER, client)
            return McpClientFilter.isPostingRead(request)
        }

        assertThat(matches("GET", "/api/job-summary/search")).isTrue()
        assertThat(matches("GET", "/api/job-summary/111")).isTrue()
        assertThat(matches("GET", "/api/job-summary/111", client = null)).isFalse()
        assertThat(matches("GET", "/api/job-summary/search", client = "web")).isFalse()
        assertThat(matches("POST", "/api/job-summary/url")).isFalse()
        assertThat(matches("GET", "/api/job-summary/review/1")).isFalse()
    }

    @Test
    @DisplayName("키 없이도 MCP 요청이면 정해 둔 계정의 일반 사용자 권한만 준다")
    fun grantsUserRole() {
        val authentication = authenticate("GET", "/api/member-job-summary")

        assertThat(authentication?.principal).isEqualTo(AuthenticatedMember(7L, MemberRole.USER))
        assertThat(authentication?.authorities?.map { it.authority }).containsExactly("ROLE_USER")
        verify(exactly = 0) { registerLimiter.tryAcquire() }
    }

    @Test
    @DisplayName("MCP 요청 표시가 없으면 인증하지 않는다")
    fun ignoresOtherClients() {
        assertThat(authenticate("POST", "/api/job-summary/url", client = null)).isNull()
        assertThat(authenticate("POST", "/api/job-summary/url", client = "web")).isNull()
        verify(exactly = 0) { registerLimiter.tryAcquire() }
    }

    @Test
    @DisplayName("MCP 도구가 부르지 않는 API 는 인증하지 않는다")
    fun rejectsOtherApis() {
        assertThat(authenticate("GET", "/api/admin/incidents")).isNull()
        assertThat(authenticate("DELETE", "/api/member-job-summary")).isNull()
        // 추천 점수와 비중은 로그인한 본인에게만 줌
        assertThat(authenticate("GET", "/api/recommendation/postings/1")).isNull()
        assertThat(authenticate("GET", "/api/recommendation/weights")).isNull()
        assertThat(authenticate("PUT", "/api/recommendation/weights")).isNull()
        assertThat(authenticate("GET", "/api/recommendation/compute")).isNull()
        assertThat(authenticate("POST", "/api/recommendation/compute")).isNull()
    }

    @Test
    @DisplayName("계정을 설정하지 않으면 꺼져 있다")
    fun disabledWithoutMember() {
        assertThat(authenticate("GET", "/api/member-job-summary", properties = McpProperties(null))).isNull()
    }

    @Test
    @DisplayName("등록 한도를 넘으면 429 로 끝내고 뒤로 넘기지 않는다")
    fun rejectsOverLimit() {
        every { registerLimiter.tryAcquire() } returns false

        listOf("/api/job-summary/url", "/api/job-summary/text").forEach { path ->
            assertThat(authenticate("POST", path)).isNull()
            assertThat(response.status).isEqualTo(429)
            assertThat(chain.request).isNull()
        }
    }

    @Test
    @DisplayName("이미 로그인한 요청은 계정을 바꾸지 않는다")
    fun keepsLoggedInMember() {
        val loggedIn = UsernamePasswordAuthenticationToken("member", null, emptyList())
        SecurityContextHolder.getContext().authentication = loggedIn

        assertThat(authenticate("POST", "/api/job-summary/url")).isSameAs(loggedIn)
        verify(exactly = 0) { registerLimiter.tryAcquire() }
    }
}
