package com.hirelog.api.auth.infra.mcp

import com.hirelog.api.common.config.properties.McpProperties
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.logging.log
import com.hirelog.api.member.domain.MemberRole
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * 로그인 없는 MCP 요청을 정해 둔 계정에 연결
 *
 * 정책:
 * - 헤더는 비밀값이 아니라 웹 요청과 가르는 표시. 누구나 붙일 수 있음을 전제로 함
 * - 계정이 관리자여도 언제나 일반 사용자 권한만 줌
 * - MCP 도구가 부르는 API 만 허용하고 등록은 전체 합계로 제한
 */
@Component
class McpClientFilter(
    private val properties: McpProperties,
    private val registerLimiter: McpRegisterLimiter
) : OncePerRequestFilter() {

    companion object {
        const val HEADER = "X-Hirelog-Client"
        const val MCP_CLIENT = "mcp"

        private val REGISTER_APIS = setOf(
            HttpMethod.POST.name() to "/api/job-summary/url",
            HttpMethod.POST.name() to "/api/job-summary/text"
        )
        private val ALLOWED = REGISTER_APIS + (HttpMethod.GET.name() to "/api/member-job-summary")
        private val POSTING_READ_PATH = Regex("/api/job-summary/[^/]+")

        // 웹은 로그인 필수, 로그인 없는 MCP 만 예외 (비밀값 아님). 인증은 부여하지 않음
        fun isPostingRead(request: HttpServletRequest): Boolean =
            request.method == HttpMethod.GET.name() &&
                request.getHeader(HEADER) == MCP_CLIENT &&
                POSTING_READ_PATH.matches(request.requestURI)
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val memberId = properties.memberId
        val api = request.method to request.requestURI
        if (memberId == null || api !in ALLOWED || !isAnonymousMcp(request)) {
            filterChain.doFilter(request, response)
            return
        }

        if (api in REGISTER_APIS && !registerLimiter.tryAcquire()) {
            log.warn("[MCP_REGISTER_LIMIT_EXCEEDED] path={}", request.requestURI)
            response.status = HttpStatus.TOO_MANY_REQUESTS.value()
            return
        }

        SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(
            AuthenticatedMember(memberId, MemberRole.USER),
            null,
            listOf(SimpleGrantedAuthority("ROLE_${MemberRole.USER}"))
        )
        filterChain.doFilter(request, response)
    }

    private fun isAnonymousMcp(request: HttpServletRequest): Boolean =
        request.getHeader(HEADER) == MCP_CLIENT && SecurityContextHolder.getContext().authentication == null
}
