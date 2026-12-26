package com.hirelog.api.auth.infra.mcp

import com.hirelog.api.common.config.properties.McpProperties
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.member.domain.MemberRole
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpMethod
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.security.MessageDigest

/**
 * MCP 서버 전용 키 인증
 *
 * 정책:
 * - MCP 는 누구나 연결하므로 계정이 관리자여도 언제나 일반 사용자 권한만 줌
 * - 키가 새도 피해가 커지지 않게 MCP 도구가 부르는 API 에서만 받음
 */
@Component
class McpServiceKeyFilter(
    private val properties: McpProperties
) : OncePerRequestFilter() {

    companion object {
        const val HEADER = "X-Mcp-Service-Key"

        private val ALLOWED = setOf(
            HttpMethod.POST.name() to "/api/job-summary/url",
            HttpMethod.POST.name() to "/api/job-summary/text",
            HttpMethod.GET.name() to "/api/member-job-summary"
        )
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val memberId = properties.memberId
        if (memberId != null && isAllowed(request) && hasValidKey(request)) {
            SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(
                AuthenticatedMember(memberId, MemberRole.USER),
                null,
                listOf(SimpleGrantedAuthority("ROLE_${MemberRole.USER}"))
            )
        }
        filterChain.doFilter(request, response)
    }

    private fun isAllowed(request: HttpServletRequest): Boolean =
        (request.method to request.requestURI) in ALLOWED

    private fun hasValidKey(request: HttpServletRequest): Boolean {
        val key = request.getHeader(HEADER) ?: return false
        if (properties.serviceKey.isBlank()) return false
        return MessageDigest.isEqual(key.toByteArray(), properties.serviceKey.toByteArray())
    }
}
