package com.hirelog.api.auth.infra.careersync

import com.hirelog.api.common.config.properties.CareerSyncProperties
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.logging.log
import com.hirelog.api.member.domain.MemberRole
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter
import java.security.MessageDigest

/**
 * 동기화 경로에서만 쓰는 쓰기 전용 키
 *
 * @Component 금지: 모든 요청의 서블릿 필터로도 자동 등록됨
 */
class CareerSyncKeyFilter(
    private val properties: CareerSyncProperties,
) : OncePerRequestFilter() {
    companion object {
        const val HEADER = "X-Career-Sync-Key"
        const val PATH_PREFIX = "/api/career-sync/"
        const val ROLE = "CAREER_SYNC"
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val memberId = properties.memberId
        if (memberId != null && request.requestURI.startsWith(PATH_PREFIX) && hasKey(request)) {
            SecurityContextHolder.getContext().authentication =
                UsernamePasswordAuthenticationToken(
                    AuthenticatedMember(memberId, MemberRole.USER),
                    null,
                    listOf(SimpleGrantedAuthority("ROLE_$ROLE")),
                )
        }
        filterChain.doFilter(request, response)
    }

    private fun hasKey(request: HttpServletRequest): Boolean {
        val expected = properties.key?.takeIf { it.isNotBlank() }
        val given = request.getHeader(HEADER)
        val matched = expected != null && given != null && MessageDigest.isEqual(given.toByteArray(), expected.toByteArray())
        if (!matched && given != null) log.warn("[CAREER_SYNC_KEY_REJECTED] path={}", request.requestURI)
        return matched
    }
}
